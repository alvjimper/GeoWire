package es.radartensiones.datos

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.DateTimeException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** La respuesta llegó, pero no es de fiar. Los datos anteriores se conservan. */
class Anomalia(mensaje: String) : IOException(mensaje)

/** Un número o una fecha ilegibles son tan fallo de la fuente como un error de red. El resto son errores de la app. */
fun esFalloDeFuente(x: Exception) = x is IOException || x is IllegalArgumentException || x is DateTimeException ||
    x is IndexOutOfBoundsException || x is NoSuchElementException

class ErrorHttp(val codigo: Int, servidor: String) : IOException("$servidor respondió $codigo")

inline fun exigir(condicion: Boolean, mensaje: () -> String) {
    if (!condicion) throw Anomalia(mensaje())
}

fun dia(fecha: String): Int = LocalDate.parse(fecha).toEpochDay().toInt()
fun dia(fecha: LocalDate): Int = fecha.toEpochDay().toInt()
fun fecha(dia: Int): LocalDate = LocalDate.ofEpochDay(dia.toLong())
fun codificar(texto: String): String = URLEncoder.encode(texto, "UTF-8")

/** Las respuestas se leen al vuelo: ningún archivo descargado se guarda. */
interface Red {
    suspend fun <T> abrir(url: String, acepta: String = "*/*", leer: (InputStream) -> T): T

    /** null si el servidor confirma que no ha cambiado desde [etag]. */
    suspend fun siCambia(url: String, etag: String): Respuesta? = Respuesta(texto(url), "")
}

class Respuesta(val texto: String, val etag: String)

suspend fun Red.texto(url: String, acepta: String = "*/*"): String = abrir(url, acepta) { it.readBytes().decodeToString() }

object RedHttp : Red {
    override suspend fun <T> abrir(url: String, acepta: String, leer: (InputStream) -> T): T = runInterruptible(Dispatchers.IO) {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", "personal-app/1.0")
            c.setRequestProperty("Accept", acepta)
            if (c.responseCode != 200) throw ErrorHttp(c.responseCode, c.url.host)
            val esperado = c.contentLengthLong
            val contada = Contada(c.inputStream)
            val r = contada.buffered(1 shl 16).use(leer)
            // HttpURLConnection no siempre avisa de un corte: se comprueba el tamaño si se leyó hasta el final.
            if (contada.fin && esperado > 0 && c.contentEncoding == null && contada.leidos < esperado) throw Anomalia("descarga incompleta de ${c.url.host}")
            r
        } finally {
            c.disconnect()
        }
    }

    /** Para lo que se pide cada hora: esperas cortas y tamaño limitado. HttpURLConnection ya pide y abre gzip. */
    override suspend fun siCambia(url: String, etag: String): Respuesta? = runInterruptible(Dispatchers.IO) {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", "personal-app/1.0")
            if (etag.isNotEmpty()) c.setRequestProperty("If-None-Match", etag)
            when (c.responseCode) {
                304 -> null
                200 -> {
                    val b = c.inputStream.use { it.readNBytes(LIMITE + 1) }
                    exigir(b.size <= LIMITE) { "${c.url.host} envía demasiado" }
                    Respuesta(b.decodeToString(), c.getHeaderField("ETag").orEmpty())
                }
                else -> throw ErrorHttp(c.responseCode, c.url.host)
            }
        } finally {
            c.disconnect()
        }
    }

    private const val LIMITE = 2_000_000

    private class Contada(private val i: InputStream) : InputStream() {
        var leidos = 0L
        var fin = false
        override fun read(): Int = i.read().also { if (it < 0) fin = true else leidos++ }
        override fun read(b: ByteArray, o: Int, n: Int): Int = i.read(b, o, n).also { if (it < 0) fin = true else leidos += it }
        override fun close() = i.close()
    }
}
