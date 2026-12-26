package es.radartensiones.datos

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FuentesTest {
    private val p = Real.paises
    private val hoy = LocalDate.of(2026, 12, 26)

    private class Falsa(private val respuestas: Map<String, String>) : Red {
        override suspend fun <T> abrir(url: String, acepta: String, leer: (java.io.InputStream) -> T): T =
            leer((respuestas.entries.firstOrNull { url.startsWith(it.key) }?.value ?: throw ErrorHttp(404, url)).byteInputStream())
    }

    // Países

    @Test fun `cada codigo lleva a su pais`() {
        assertEquals("SDN", p.porGw(625)?.iso); assertEquals("SDN", p.porFips("SU")?.iso); assertEquals("SDN", p.porIso2("sd")?.iso)
        // Trampas de FIPS: AU es Austria, IS es Israel, GM es Alemania y SF es Sudáfrica.
        assertEquals("AUT", p.porFips("AU")?.iso); assertEquals("ISR", p.porFips("IS")?.iso)
        assertEquals("DEU", p.porFips("GM")?.iso); assertEquals("ZAF", p.porFips("SF")?.iso)
        assertEquals("SRB", p.porGw(345)?.iso); assertEquals("YEM", p.porGw(678)?.iso); assertEquals("XKX", p.porFips("KV")?.iso)
    }

    @Test fun `los paises de la tabla son los del mapa`() {
        val mapa = Json.parseToJsonElement(File("src/main/assets/mapa/paises.geojson").readText()).jsonObject.getValue("features").jsonArray
            .map { it.jsonObject.getValue("properties").jsonObject.texto("iso") }.filterNot { it.startsWith("x-") }.toSet()
        assertEquals(mapa, p.lista.map { it.iso }.toSet())
    }

    @Test fun `los regimenes apuntan a paises que existen y no estan caducados`() {
        val r = Json.parseToJsonElement(File("src/main/assets/datos/regimenes.json").readText()).jsonArray.map { it.jsonObject }
        assertEquals(33, r.size)
        // Fuera lo que no se aplica a nadie o no es obligatorio.
        assertTrue(r.none { it.texto("iso") in setOf("CHN", "BIH", "BDI", "NER", "TUR") })
        for (x in r) {
            assertTrue(p.porIso(x.texto("iso")) != null)
            assertTrue(x.texto("ambito") in setOf("pais", "personas"))
            assertTrue(x.texto("prueba").isNotEmpty())
            assertTrue(x.texto("caduca").isEmpty() || x.texto("caduca") > x.texto("revisado"))
        }
    }

    // CSV

    @Test fun `el csv admite comas, comillas y saltos dentro de un campo`() {
        val f = Csv.leer("\uFEFFa,b\r\n\"1,5\",\"di \"\"hola\"\"\nadiós\"\r\n2,\n".byteInputStream()) { it.filas().toList() to it.columna("a") }
        assertEquals(listOf(listOf("1,5", "di \"hola\"\nadiós"), listOf("2", "")) to 0, f)
    }

    @Test fun `un csv cortado, vacio o sin una columna es una anomalia`() {
        assertThrows(Anomalia::class.java) { Csv.leer("a,b\n1,\"x".byteInputStream()) { it.filas().count() } }
        assertThrows(Anomalia::class.java) { Csv.leer("a,b\n1".byteInputStream()) { it.filas().count() } }
        assertThrows(Anomalia::class.java) { Csv.leer("".byteInputStream()) { } }
        assertThrows(Anomalia::class.java) { Csv.leer("a,b\n".byteInputStream()) { it.columna("c") } }
    }

    // UCDP

    private fun evento(id: Int, dia: String, muertes: Int = 10, gw: Int = 625, fin: String = dia) =
        Evento(id, 0.0, 0.0, muertes, muertes, muertes, dia(dia), dia(fin), 1, gw, 1, 1, "a", "b")

    private fun archivo(desde: String, hasta: String) = ArchivoUcdp("x", LocalDate.parse(desde), LocalDate.parse(hasta))

    @Test fun `detecta los archivos de UCDP y sus meses`() {
        val base = "https://ucdp.uu.se/downloads/candidateged/GEDEvent_"
        val a = Ucdp.archivos("""<a href="${base}v27_0_1.csv"> <a href="${base}v26_0_10.csv"> <a href="${base}v26_01_26_09.csv"> <a href="${base}v26_0_10.csv">""")
        assertEquals(listOf("2026-01-01/2026-09-30", "2026-10-01/2026-10-31", "2027-01-01/2027-01-31"), a.map { "${it.desde}/${it.hasta}" })
        assertEquals(listOf(true, false, false), a.map { it.acumulado })
    }

    @Test fun `un evento repetido cuenta una vez y gana el archivo mas reciente`() {
        val oct = archivo("2026-10-01", "2026-10-31") to listOf(evento(1, "2026-10-05", 10), evento(2, "2026-10-06"))
        val nov = archivo("2026-11-01", "2026-11-30") to listOf(evento(1, "2026-10-05", 15), evento(3, "2026-11-02"))
        val l = Ucdp.combinar(listOf(oct, nov), emptyList(), emptyList(), emptyList())
        assertEquals(listOf(1, 2, 3), l.eventos.map { it.id }.sorted())
        assertEquals(15, l.eventos.first { it.id == 1 }.mejor)
        assertEquals(25, l.serie.first { it.mes == 202610 }.mejor)
    }

    @Test fun `un archivo que rehace un mes retira lo que UCDP ha quitado`() {
        val l = Ucdp.combinar(listOf(archivo("2026-11-01", "2026-11-30") to listOf(evento(2, "2026-11-03"))), listOf(evento(1, "2026-11-02"), evento(9, "2026-10-02")), emptyList(), emptyList())
        assertEquals(listOf(2, 9), l.eventos.map { it.id }.sorted())
    }

    @Test fun `las ventanas no crecen y los meses viejos de la serie se conservan`() {
        val serie = (1..11).map { MesUcdp(625, 202600 + it, 100 + it, 0, 0) } + MesUcdp(625, 202512, 99, 0, 0)
        val l = Ucdp.combinar(listOf(archivo("2026-12-01", "2026-12-31") to listOf(evento(5, "2026-12-03", 7))), listOf(evento(1, "2026-06-10"), evento(2, "2026-11-10", 4)), serie, emptyList())
        assertEquals(LocalDate.of(2026, 12, 31), l.hasta)
        assertEquals(listOf(2, 5), l.eventos.map { it.id }.sorted()) // 180 días: desde el 5 de julio
        val s = l.serie.associate { it.mes to it.mejor }
        assertNull(s[202512])
        assertEquals(107, s[202607]) // solo se conoce a medias: queda el valor guardado
        assertNull(s[202608]); assertEquals(4, s[202611]); assertEquals(7, s[202612])
    }

    @Test fun `un evento que acaba despues del mes publicado no adelanta la fecha`() {
        val previo = evento(1, "2026-11-25", fin = "2026-12-03")
        val l = Ucdp.combinar(listOf(archivo("2026-11-01", "2026-11-30") to listOf(evento(2, "2026-11-03"))), listOf(previo), emptyList(), emptyList(), LocalDate.of(2026, 11, 30))
        assertEquals(LocalDate.of(2026, 11, 30), l.hasta)
        assertEquals(setOf(202611), l.serie.map { it.mes }.toSet())
    }

    @Test fun `un evento entre dos meses se reparte por dias`() {
        val l = Ucdp.combinar(listOf(archivo("2026-10-01", "2026-11-30") to listOf(evento(1, "2026-10-31", 40, fin = "2026-11-03"))), emptyList(), emptyList(), emptyList())
        assertEquals(mapOf(202610 to 10, 202611 to 30), l.serie.associate { it.mes to it.mejor })
    }

    private val cabecera = "id,latitude,longitude,best,low,high,date_start,date_end,where_prec,country_id,type_of_violence,conflict_new_id,side_a,side_b,adm_1\n"

    @Test fun `un codigo de pais desconocido se ve, no se ignora`() {
        val e = assertThrows(Anomalia::class.java) { Ucdp.leer((cabecera + "1,1,1,1,1,1,2026-11-01,2026-11-01,1,9999,1,1,a,b,\n").byteInputStream(), p) }
        assertTrue(e.message!!.contains("9999"))
    }

    @Test fun `UCDP sin novedades no descarga nada y un archivo pequeno se rechaza`() = runTest {
        val url = "https://ucdp.uu.se/downloads/candidateged/GEDEvent_v26_0_11.csv"
        val red = Falsa(mapOf(url to cabecera + "1,1,1,1,1,1,2026-11-01,2026-11-01,1,625,1,1,a,b,\n", Ucdp.PAGINA to "<a href=\"$url\">"))
        assertNull(Ucdp.bajar(red, p, setOf("GEDEvent_v26_0_11.csv"), emptyList(), emptyList(), hoy))
        assertTrue(runCatching { Ucdp.bajar(red, p, emptySet(), emptyList(), emptyList(), hoy) }.exceptionOrNull() is Anomalia)
        assertTrue(runCatching { Ucdp.bajar(Falsa(mapOf(Ucdp.PAGINA to "en obras")), p, emptySet(), emptyList(), emptyList(), hoy) }.exceptionOrNull() is Anomalia)
    }

    // GDELT

    private fun zip(filas: Int, columnas: Int = 58, raro: Int = 0): ByteArray {
        val codigos = p.lista.mapNotNull { it.fips.firstOrNull() }
        return ByteArrayOutputStream().also { b ->
            ZipOutputStream(b).use { z ->
                z.putNextEntry(ZipEntry("a.csv"))
                repeat(filas) { i ->
                    val c = Array(columnas) { "" }
                    c[29] = if (i % 4 == 0) "4" else "1"
                    if (columnas > 51) c[51] = if (i < raro) "??" else codigos[i % codigos.size]
                    z.write((c.joinToString("\t") + "\n").toByteArray())
                }
            }
        }.toByteArray()
    }

    @Test fun `GDELT cuenta por pais y rechaza dias cortos, cortados o con otro formato`() {
        val d = Gdelt.leer(zip(20_000, raro = 5).inputStream(), p, hoy)
        assertEquals(19_995, d.filas.sumOf { it.total }); assertEquals(mapOf("??" to 5), d.sinAsignar)
        assertThrows(Anomalia::class.java) { Gdelt.leer(zip(100).inputStream(), p, hoy) }
        assertThrows(Anomalia::class.java) { Gdelt.leer(zip(20_000, columnas = 61).inputStream(), p, hoy) }
        assertThrows(Anomalia::class.java) { Gdelt.leer(zip(20_000, raro = 900).inputStream(), p, hoy) }
        assertThrows(Anomalia::class.java) { Gdelt.leer("<html>error</html>".byteInputStream(), p, hoy) }
        assertThrows(IOException::class.java) { Gdelt.leer(zip(20_000).let { it.copyOf(it.size / 2) }.inputStream(), p, hoy) }
    }

    @Test fun `GDELT pide solo los dias que faltan de la ventana`() {
        assertEquals(28, Gdelt.faltan(emptyList(), hoy).size)
        assertEquals(listOf(hoy.minusDays(1)), Gdelt.faltan((2L..28L).map { dia(hoy.minusDays(it)) }, hoy))
    }

    // OpenSanctions

    @Test fun `una persona de dos paises cuenta en ambos y los barcos van aparte`() {
        val l = OpenSanctions.leer(
            ("id,schema,countries,last_seen\n1,Person,ru;sy;ru,2026-12-20T00:00:00\n2,Vessel,ru,2026-12-25T01:00:00\n3,Company,ua-cri,2026-12-01\n4,Person,qq,2026-12-01\n5,Person,,2026-12-01\n").byteInputStream(), p,
        )
        assertEquals(setOf("RUS 1 0 1", "SYR 1 0 0", "UKR 0 1 0"), l.filas.map { "${it.iso} ${it.personas} ${it.entidades} ${it.otros}" }.toSet())
        assertEquals(mapOf("qq" to 1), l.sinAsignar); assertEquals(dia("2026-12-25"), l.hasta); assertEquals(5, l.total)
    }

    // Elecciones

    private fun fila(id: String, iso: String, fecha: String, precision: Int = 11, raiz: String = "Q858439", jur: String = iso, nombre: String = "x") =
        Elecciones.Fila(id, nombre, iso, LocalDate.parse(fecha), precision, raiz, jur)

    private fun orden(vararg f: Elecciones.Fila) = Elecciones.ordenar(f.toList(), p, hoy).map { "${it.iso} ${it.tipo} ${fecha(it.fecha)} ${it.certeza}" }

    @Test fun `solo entran elecciones nacionales`() {
        val leg = "Q1076105"
        assertEquals(
            listOf("NGA presidenciales 2027-01-16 dia", "FIN legislativas 2027-04-18 dia"),
            orden(
                fila("1", "DEU", "2027-04-18", raiz = leg, jur = "", nombre = "Saarland state election"),
                fila("2", "FIN", "2027-04-18", raiz = leg),
                fila("3", "NGA", "2027-01-16", jur = "", nombre = "2027 Nigerian presidential election"),
                fila("4", "KOR", "2027-02-01", raiz = leg, nombre = "2027 South Korean by-elections"),
            ),
        )
    }

    @Test fun `dos fechas en Wikidata son una fecha dudosa`() {
        val e = Elecciones.ordenar(listOf(fila("1", "FRA", "2027-04-11"), fila("1", "FRA", "2027-04-25")), p, hoy).single()
        assertEquals("dudosa", e.certeza); assertEquals("2027-04-25", e.otrasFechas)
    }

    @Test fun `una cita vaga cede ante otra precisa y caduca al final del ano`() {
        assertEquals(listOf("SRB presidenciales 2026-12-27 dia"), orden(fila("1", "SRB", "2026-12-27"), fila("2", "SRB", "2027-01-01", 9)))
        assertEquals(emptyList<String>(), orden(fila("1", "LBN", "2026-01-01", 9), fila("2", "ESP", "2026-12-20"), fila("3", "ESP", "2028-01-20")))
        assertEquals(listOf("AGO presidenciales 2027-01-01 anio"), orden(fila("1", "AGO", "2027-01-01", 9)))
    }

    // Respuestas que no son lo que dicen ser

    @Test fun `los errores disfrazados de respuesta se detectan`() {
        assertThrows(Anomalia::class.java) { PortWatch.leer("""{"error":{"code":400}}""") }
        assertThrows(Anomalia::class.java) { PortWatch.leer("<html>") }
        assertThrows(Anomalia::class.java) { Basicos.leerBanco("""[{"message":[{"id":"120"}]}]""", "pib", p) }
        assertThrows(Anomalia::class.java) { Ficha.leerResumen("""{"title":"x"}""", "ESP", 0) }
    }

    @Test fun `el Banco Mundial descarta agregados y valores vacios`() {
        val t = """[{},[{"countryiso3code":"AFE","date":"2025","value":1},{"countryiso3code":"ESP","date":"2025","value":49.5},{"countryiso3code":"FRA","date":"2025","value":null}]]"""
        assertEquals(listOf("ESP 2025 49.5"), Basicos.leerBanco(t, "poblacion", p).map { "${it.iso} ${it.anio} ${it.valor}" })
    }

    @Test fun `los titulares nombran el pais y no repiten el teletipo`() {
        fun a(t: String, u: String) = """{"url":"https://$u","title":"$t","seendate":"20261226T091635Z","domain":"$u","language":"ENGLISH"}"""
        val largo = "Sudan talks resume in Geneva after months of stalemate and pressure"
        val t = Ficha.leerTitulares("""{"articles":[${a("$largo – Uno", "a.com")},${a("$largo - Dos", "b.com")},${a("Christmas message", "c.com")}]}""", p.porIso("SDN")!!, p)
        assertEquals(listOf("a.com"), t.map { it.medio }); assertEquals(dia("2026-12-26"), t[0].dia)
        assertEquals(0, Ficha.leerTitulares("{}", p.porIso("SDN")!!, p).size)
    }

    @Test fun `un titular de otro lugar con nombre parecido no vale`() {
        fun n(iso: String, t: String) = Ficha.nombra(t, p.porIso(iso)!!, p)
        assertFalse(n("MEX", "High wind warning issued for parts of New Mexico and Texas"))
        assertTrue(n("MEX", "Mexico and New Mexico sign water deal"))
        assertFalse(n("NER", "Nigeria swears in new army chief")); assertTrue(n("NER", "Niger closes border"))
        assertFalse(n("OMN", "Woman rescued in Romania")); assertFalse(n("SDN", "South Sudan talks stall")); assertFalse(n("GIN", "Papua New Guinea floods"))
        assertTrue(n("IRN", "Irans navy issues warning")); assertTrue(n("CHN", "China raises tariffs")); assertTrue(n("COD", "DR Congos capital floods"))
        assertFalse(n("COG", "Democratic Republic of Congo votes"))
        assertTrue(Ficha.urlTitulares(p.porIso("IRN")!!).endsWith("query=Iran")); assertTrue(Ficha.urlTitulares(p.porIso("ZAF")!!).contains("%22South"))
    }

    // Copia inicial

    @Test fun `la copia inicial es completa y coherente`() {
        val s = Real.semilla
        assertEquals(Fuente.entries.map { it.name }.toSet(), s.estados.map { it.fuente }.toSet())
        assertEquals(12, s.serie.map { it.mes }.distinct().size)
        assertEquals(28, s.prensa.map { it.dia }.distinct().size)
        assertEquals(28, s.pasos.map { it.paso }.distinct().size)
        assertTrue(s.serie.all { it.baja <= it.mejor && it.mejor <= it.alta })
        assertTrue(s.prensa.all { it.conflicto <= it.total })
        val ventana = es.radartensiones.calculo.Ventana(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))
        for (gw in listOf(369, 625, 678)) {
            val eventos = Real.eventos.filter { it.paisGw == gw }.sumOf(ventana::muertes)
            assertEquals(eventos, s.serie.first { it.paisGw == gw && it.mes == 202611 }.mejor.toDouble(), 0.51)
        }
        println("SERIE Ucrania ${s.serie.filter { it.paisGw == 369 }.map { "${it.mes}:${it.mejor}" }}")
    }
}
