package es.radartensiones.datos

import java.io.InputStream
import java.io.Reader

/** Lector de CSV al vuelo (RFC 4180): admite comas, comillas y saltos de línea dentro de un campo. */
class Csv private constructor(private val r: Reader) {
    private val cabecera: List<String>
    private val campo = StringBuilder()

    init {
        cabecera = fila()?.mapIndexed { i, s -> if (i == 0) s.removePrefix("\uFEFF") else s } ?: throw Anomalia("respuesta vacía")
    }

    fun columna(nombre: String): Int = cabecera.indexOf(nombre).also { exigir(it >= 0) { "falta la columna $nombre" } }

    /** Las filas con otro número de columnas delatan un archivo cortado o un cambio de formato. */
    fun filas(): Sequence<List<String>> = generateSequence { fila() }.filter { it.size > 1 || it[0].isNotEmpty() }
        .onEach { exigir(it.size == cabecera.size) { "fila con ${it.size} columnas en vez de ${cabecera.size}" } }

    private fun fila(): List<String>? {
        var c = r.read()
        if (c < 0) return null
        val f = ArrayList<String>(16)
        campo.setLength(0)
        while (true) {
            when (c) {
                -1, '\n'.code -> return f.apply { add(campo.toString()) }
                '\r'.code -> Unit
                ','.code -> { f.add(campo.toString()); campo.setLength(0) }
                '"'.code -> {
                    while (true) {
                        c = r.read()
                        if (c < 0) throw Anomalia("archivo cortado")
                        if (c == '"'.code) {
                            c = r.read()
                            if (c != '"'.code) break
                        }
                        campo.append(c.toChar())
                    }
                    continue
                }
                else -> campo.append(c.toChar())
            }
            c = r.read()
        }
    }

    companion object {
        fun <T> leer(entrada: InputStream, uso: (Csv) -> T): T = uso(Csv(entrada.bufferedReader()))
    }
}
