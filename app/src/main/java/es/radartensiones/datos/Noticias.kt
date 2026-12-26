package es.radartensiones.datos

import java.io.StringReader
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.SAXParserFactory
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/**
 * Canales cuyas condiciones permiten el uso personal (docs/fuentes.md). [horas]: cada cuánto se consultan como mucho.
 * No entran en el índice: un titular muy repetido no es más tensión.
 */
enum class Canal(val medio: String, val url: String, val ingles: Boolean = false, val horas: Int = 1) {
    BBC_MUNDO("BBC Mundo", "https://feeds.bbci.co.uk/mundo/rss.xml"),
    BBC("BBC News", "https://feeds.bbci.co.uk/news/world/rss.xml", ingles = true),
    GUARDIAN("The Guardian", "https://www.theguardian.com/world/rss", ingles = true),
    EURONEWS("Euronews", "https://es.euronews.com/rss"),
    EUROPA_PRESS("Europa Press", "https://www.europapress.es/rss/rss.aspx?ch=00069"),
    ONU("Noticias ONU", "https://news.un.org/feed/subscribe/es/news/all/rss.xml", horas = 6), // Publica poco y no comprime.
    GLOBAL_VOICES("Global Voices", "https://es.globalvoices.org/feed/", horas = 6),
    LEMMY("Lemmy", "https://lemmy.world/api/v3/post/list?community_name=world&sort=Hot&limit=30", ingles = true),
}

object Noticias {
    /** Lo que se conserva. Cada consulta sustituye entera a la anterior del mismo canal, así que no se acumula. */
    const val HORAS = 48
    const val POR_CANAL = 60
    private const val HORA = 3_600_000L
    private val turno = Mutex()

    /** Pide los canales a la vez, para encender la radio una sola vez. Devuelve los que han fallado. */
    suspend fun actualizar(base: Base, paises: Paises, red: Red = RedHttp, reloj: Clock = Clock.systemUTC(), minimo: Long = 0): List<Canal> = turno.withLock {
        val datos = base.datos()
        val ahora = reloj.millis()
        val previos = datos.canales().associateBy { it.canal }
        // Cinco minutos de margen: Android no lanza la tarea a la hora exacta.
        val toca = Canal.entries.filter { c -> (previos[c.name]?.intento ?: 0).let { ahora - it >= maxOf(minimo, if (c.horas > 1) c.horas * HORA - HORA / 12 else 0) || it > ahora } }
        val nombres = Nombres(paises)
        val resultados = coroutineScope { toca.map { c -> async { c to pedir(c, previos[c.name], red, nombres, ahora) } }.awaitAll() }
        // Si no contesta nadie, el problema es la conexión: no se anota y se reintenta a la próxima.
        if (resultados.none { it.second.isSuccess }) return@withLock toca
        base.transaccion {
            for ((c, r) in resultados) {
                val previo = previos[c.name] ?: EstadoCanal(c.name, 0, 0)
                r.onSuccess { n ->
                    if (n.noticias != null) { quitarNoticias(c.name); ponerNoticias(n.noticias) }
                    ponerCanal(EstadoCanal(c.name, ahora, ahora, n.etag))
                }.onFailure { ponerCanal(previo.copy(intento = ahora, fallos = previo.fallos + 1)) }
            }
            recortarNoticias(ahora - HORAS * HORA)
        }
        resultados.filter { it.second.isFailure }.map { it.first }
    }

    private class Lote(val noticias: List<Noticia>?, val etag: String)

    private suspend fun pedir(c: Canal, previo: EstadoCanal?, red: Red, nombres: Nombres, ahora: Long): Result<Lote> = try {
        val r = red.siCambia(c.url, previo?.etag.orEmpty())
        Result.success(if (r == null) Lote(null, previo!!.etag) else Lote(leer(c, r.texto, nombres, ahora), r.etag))
    } catch (x: Exception) {
        if (!esFalloDeFuente(x)) throw x
        Result.failure(x)
    }

    fun leer(c: Canal, texto: String, nombres: Nombres, ahora: Long): List<Noticia> {
        val todas = if (c == Canal.LEMMY) leerLemmy(texto, nombres) else leerRss(texto).map { a ->
            Noticia(a.url, c.name, limpiar(a.titulo), instante(a.fecha), nombres.en(limpiar(a.titulo), c.ingles))
        }
        val validas = todas.filter { it.titulo.isNotBlank() && it.url.startsWith("https://") }
        exigir(validas.isNotEmpty()) { "${c.medio} no trae titulares" }
        return validas.map { if (it.momento > ahora) it.copy(momento = ahora) else it }.filter { it.momento > ahora - HORAS * HORA }
            .sortedByDescending { it.momento }.distinctBy { it.url }.take(POR_CANAL)
    }

    /** Enlaza a la conversación, no a la página que comparte cada usuario. */
    private fun leerLemmy(texto: String, nombres: Nombres): List<Noticia> = objeto(texto).getValue("posts").jsonArray.map { it.jsonObject }.mapNotNull { x ->
        val p = x.getValue("post").jsonObject
        val c = x.getValue("counts").jsonObject
        if (listOf("removed", "deleted", "nsfw").any { p[it]?.jsonPrimitive?.content == "true" }) return@mapNotNull null
        val titulo = limpiar(p.texto("name"))
        Noticia(
            "https://lemmy.world/post/${p.getValue("id").jsonPrimitive.int}", Canal.LEMMY.name, titulo, Instant.parse(p.texto("published")).toEpochMilli(),
            nombres.en(titulo, true), c.getValue("score").jsonPrimitive.int, c.getValue("comments").jsonPrimitive.int,
        )
    }

    private class Articulo(var titulo: String = "", var url: String = "", var fecha: String = "")

    private fun leerRss(texto: String): List<Articulo> {
        val lista = ArrayList<Articulo>()
        val lector = object : DefaultHandler() {
            private var actual: Articulo? = null
            private val t = StringBuilder()
            private var nivel = 0
            override fun startElement(uri: String?, local: String?, nombre: String, a: Attributes?) {
                t.setLength(0)
                if (nombre == "item") { actual = Articulo(); nivel = 0 } else if (actual != null) nivel++
            }
            override fun characters(c: CharArray, i: Int, n: Int) { t.appendRange(c, i, i + n) }
            override fun endElement(uri: String?, local: String?, nombre: String) {
                val a = actual ?: return
                if (nombre == "item") { lista += a; actual = null; return }
                // Solo los hijos directos: `media:group` también puede llevar título.
                if (nivel-- == 1) when (nombre) { "title" -> a.titulo = t.toString(); "link" -> a.url = t.toString().trim(); "pubDate" -> a.fecha = t.toString().trim() }
                t.setLength(0)
            }
            /** Nada de recursos externos. */
            override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
        }
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(InputSource(StringReader(texto.trimStart('\uFEFF', ' ', '\n', '\r'))), lector)
        } catch (x: SAXException) {
            throw Anomalia("RSS ilegible: ${x.message}")
        }
        return lista.filter { it.fecha.isNotEmpty() }
    }

    private fun instante(f: String): Long = OffsetDateTime.parse(f, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()

    private val ENTIDAD = Regex("&(amp|quot|apos|lt|gt|nbsp|#\\d{1,6});")
    private fun limpiar(t: String) = ENTIDAD.replace(t) { m ->
        when (val e = m.groupValues[1]) { "amp" -> "&"; "quot" -> "\""; "apos" -> "'"; "lt" -> "<"; "gt" -> ">"; "nbsp" -> " "; else -> String(Character.toChars(e.drop(1).toInt().coerceAtMost(0x10FFFF))) }
    }.replace(Regex("\\s+"), " ").trim().take(300)
}

/** Reconoce los países que nombra un titular. Una sola expresión por idioma, con lo más largo primero: "Sudán del Sur" no es "Sudán". */
class Nombres(paises: Paises) {
    private class Tabla(pares: List<Pair<String, String>>) {
        private val iso = pares.toMap()
        private val regla = Regex("(?<![\\p{L}\\p{N}])(" + iso.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\p{N}])")
        /** Distingue mayúsculas y tildes: "irán" es un verbo y "us", un pronombre. */
        fun en(t: String) = regla.findAll(t).map { iso.getValue(it.value) }.filter { it.isNotEmpty() }.distinct().sorted().toList()
    }

    private val espanol = Tabla(paises.lista.filter { it.iso !in DUDOSOS_ES }.map { it.nombre to it.iso } + ALIAS_ES)
    private val ingles = Tabla(paises.lista.filter { it.iso !in DUDOSOS_EN }.map { it.ingles to it.iso } + ALIAS_EN)

    /** Separados y rodeados por comas, para buscarlos en la base: ",SDN,TCD,". */
    fun en(titulo: String, enIngles: Boolean): String = (if (enIngles) ingles else espanol).en(titulo).let { if (it.isEmpty()) "" else it.joinToString(",", ",", ",") }

    private companion object {
        /** También son una ciudad española, un estado de EE. UU. o nombres de persona. */
        val DUDOSOS_ES = setOf("GRD")
        val DUDOSOS_EN = setOf("GEO", "JOR", "TCD")

        val ALIAS_ES = listOf(
            "EE.UU." to "USA", "EE. UU." to "USA", "EE UU" to "USA", "EEUU" to "USA", "Washington" to "USA", "Kiev" to "UKR", "Kyiv" to "UKR", "Moscú" to "RUS", "Kremlin" to "RUS",
            "Pekín" to "CHN", "Teherán" to "IRN", "Gaza" to "PSE", "Cisjordania" to "PSE", "Sahara Occidental" to "ESH", "Myanmar" to "MMR", "Mali" to "MLI", "Líbano" to "LBN", "Arabia Saudita" to "SAU", "Irak" to "IRQ", "Iraq" to "IRQ",
            "República Democrática del Congo" to "COD", "RDC" to "COD", "RD Congo" to "COD", "Reino Unido" to "GBR", "Londres" to "GBR", "Bielorrusia" to "BLR", "Caracas" to "VEN", "La Habana" to "CUB",
            "Congo" to "", "República del Congo" to "COG", // A secas suele ser la R. D. del Congo: no se adivina.
            "Nuevo México" to "", "Golfo de México" to "", "golfo de México" to "", "Golfo de Guinea" to "", "golfo de Guinea" to "", "Irlanda del Norte" to "GBR", "Washington Post" to "",
        )
        val ALIAS_EN = listOf(
            "US" to "USA", "U.S." to "USA", "United States" to "USA", "UK" to "GBR", "Britain" to "GBR", "Kyiv" to "UKR", "Kiev" to "UKR", "Moscow" to "RUS", "Kremlin" to "RUS", "China" to "CHN", "Beijing" to "CHN",
            "Tehran" to "IRN", "Gaza" to "PSE", "West Bank" to "PSE", "Myanmar" to "MMR", "Burma" to "MMR", "DR Congo" to "COD", "DRC" to "COD", "Democratic Republic of the Congo" to "COD", "Democratic Republic of Congo" to "COD",
            "Bosnia" to "BIH", "Gambia" to "GMB", "Bahamas" to "BHS", "Trinidad" to "TTO", "Tbilisi" to "GEO", "Amman" to "JOR", "N'Djamena" to "TCD", "Chadian" to "TCD",
            "New Mexico" to "", "Gulf of Mexico" to "", "Gulf of Guinea" to "", "New Jersey" to "", "New Britain" to "", "Northern Ireland" to "GBR",
        )
    }
}
