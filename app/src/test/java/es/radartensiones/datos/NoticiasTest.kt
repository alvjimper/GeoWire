package es.radartensiones.datos

import es.radartensiones.calculo.Actualidad
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticiasTest {
    private val nombres = Nombres(Real.paises)
    private val ahora = Instant.parse("2026-12-26T12:00:00Z").toEpochMilli()
    private fun es(t: String) = nombres.en(t, false)
    private fun en(t: String) = nombres.en(t, true)
    private fun rss(vararg x: Triple<String, String, String>) = "<?xml version=\"1.0\"?><rss><channel><title>Canal</title>" +
        x.joinToString("") { (t, u, f) -> "<item><title>$t</title><media:group xmlns:media=\"m\"><title>foto</title></media:group><link>$u</link><pubDate>$f</pubDate></item>" } + "</channel></rss>"
    private fun leer(texto: String, c: Canal = Canal.EURONEWS) = Noticias.leer(c, texto, nombres, ahora)

    @Test fun `un titular nombra al pais correcto`() {
        assertEquals(",SSD,", es("Sudán del Sur aplaza las elecciones"))
        assertEquals(",IRN,USA,", es("EE.UU. e Irán vuelven a negociar"))
        assertEquals("", es("Los precios irán a la baja en Granada")); assertEquals("", es("Nuevo México declara la emergencia"))
        assertEquals(",NGA,", es("Nigeria cambia de Gobierno")); assertEquals(",NER,", es("Níger cierra la frontera"))
        assertEquals(",COD,", es("La R. D. del Congo pide ayuda")); assertEquals("", es("El Congo pide ayuda"))
        assertEquals(",USA,", en("US senators visit base")); assertEquals("", en("They told us about Georgia and Jordan"))
        assertEquals(",COD,", en("Democratic Republic of the Congo votes")); assertEquals(",PSE,", en("Christmas in Gaza"))
    }

    @Test fun `se leen titulares y se descarta lo viejo, lo inseguro y lo repetido`() {
        val f = "Sat, 26 Dec 2026 10:00:00 GMT"
        val l = leer(rss(
            Triple("<![CDATA[Ucrania &amp; Rusia: «tregua»]]>", "https://a/1?x=1&amp;y=2", f), Triple("Otra vez", "https://a/1?x=1&amp;y=2", f),
            Triple("Vieja", "https://a/2", "Wed, 23 Dec 2026 10:00:00 GMT"), Triple("Sin cifrar", "http://a/3", f), Triple("Guion", "javascript:alert(1)", f),
            Triple("Del futuro", "https://a/4", "Sun, 27 Dec 2026 10:00:00 +0100"),
        ))
        assertEquals(listOf("Del futuro", "Ucrania & Rusia: «tregua»"), l.map { it.titulo })
        assertEquals(ahora, l[0].momento); assertEquals("https://a/1?x=1&y=2", l[1].url); assertEquals(",RUS,UKR,", l[1].paises)
    }

    @Test fun `una respuesta que no es de fiar es una anomalia`() {
        for (t in listOf("", "<html><body>mantenimiento", "<html></html>", rss())) assertThrows(Anomalia::class.java) { leer(t) }
        assertThrows(Exception::class.java) { leer("{}", Canal.LEMMY) }.also { assertTrue(esFalloDeFuente(it)) }
    }

    @Test fun `nunca se guardan mas del maximo por canal`() {
        val f = "Sat, 26 Dec 2026 10:00:00 GMT"
        assertEquals(Noticias.POR_CANAL, leer(rss(*Array(500) { Triple("Titular $it", "https://a/$it", f) })).size)
    }

    @Test fun `la comunidad enlaza a la conversacion y omite lo retirado`() {
        fun p(id: Int, quitada: Boolean) = """{"post":{"id":$id,"name":"Sudan talks","url":"https://raro","published":"2026-12-26T06:18:23.325957Z","removed":$quitada,"deleted":false,"nsfw":false},"counts":{"score":76,"comments":8}}"""
        val l = leer("""{"posts":[${p(1, false)},${p(2, true)}]}""", Canal.LEMMY)
        assertEquals(listOf("https://lemmy.world/post/1"), l.map { it.url }); assertEquals(76, l[0].votos); assertEquals(",SDN,", l[0].paises)
    }

    @Test fun `al inicio solo llegan asuntos de tension`() {
        for (t in listOf("Ejército de Sudán denuncia ataque de fuerzas rebeldes", "US warship spotted off Cuba", "EEUU impone aranceles a Brasil", "Elecciones en Perú")) assertTrue(t, Actualidad.esAsunto(t))
        for (t in listOf("Catland abre en Bélgica: el museo de los gatos", "Heavy rain forecast after UK’s warmest Christmas", "Japan award season begins", "Spain's best summer")) assertTrue(t, !Actualidad.esAsunto(t))
    }

    @Test fun `la misma noticia en dos medios sale una vez`() {
        fun n(c: Canal, t: String, m: Long) = Noticia("https://$c/$m", c.name, t, m, nombres.en(t, c.ingles))
        val g = Actualidad.ultimaHora(listOf(
            n(Canal.BBC_MUNDO, "Ataques rusos dejan un muerto y 13 heridos en Ucrania", 1), n(Canal.EURONEWS, "Ucrania: un muerto y 13 heridos por ataques rusos en Kiev", 3),
            n(Canal.EUROPA_PRESS, "Ucrania negocia un nuevo préstamo europeo", 2), n(Canal.BBC, "Russia attacks Ukraine killing one", 4), n(Canal.EURONEWS, "Receta de Navidad", 5),
            n(Canal.LEMMY, "Ukraine war thread", 6),
        ))
        assertEquals(listOf(1, 2, 1), g.map { it.medios.size }); assertEquals(3L, g[1].primera.momento)
    }
}
