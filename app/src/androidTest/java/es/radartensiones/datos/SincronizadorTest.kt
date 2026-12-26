package es.radartensiones.datos

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.InputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SincronizadorTest {
    private val contexto: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val paises = Paises.leer(contexto.leerDatos("paises.json"))
    private lateinit var base: Base

    @Before fun abrir() { contexto.deleteDatabase(NOMBRE); base = Base.abrir(contexto, NOMBRE) }
    @After fun cerrar() { base.close(); contexto.deleteDatabase(NOMBRE) }

    private fun reloj(d: LocalDate) = Clock.fixed(d.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    private class Responde(val r: (String) -> String) : Red {
        override suspend fun <T> abrir(url: String, acepta: String, leer: (InputStream) -> T): T = leer(r(url).byteInputStream())
    }

    private suspend fun huella() = base.datos().run {
        listOf(eventos().size, serie().size, prensa().size, sancionados().size, elecciones().size, pasos().size, indicadores().size, textos().size)
    }

    private suspend fun sembrar(red: Red, d: LocalDate) = Sincronizador(base, paises, red, reloj(d)).apply { sembrar { contexto.leerDatos("semilla.json") } }

    @Test fun cualquierFalloConservaLosDatosYSeNota() = runBlocking {
        val t = System.nanoTime()
        val dia = LocalDate.of(2026, 12, 27)
        val inicial = sembrar(Responde { "" }, dia).let { huella() }
        println("RADAR copia inicial en ${(System.nanoTime() - t) / 1_000_000} ms: $inicial")
        assertTrue(inicial.all { it > 0 })
        val malas = mapOf<String, (String) -> String>(
            "error" to { throw ErrorHttp(503, "x") }, "vacía" to { "" }, "html" to { "<html>mantenimiento</html>" },
            "corta" to { if ("arcgis" in it) """{"features":[]}""" else if ("worldbank" in it) "[{},[]]" else "id,schema,countries,last_seen,e,eLabel,iso,fecha,prec,raiz,jiso\n" },
        )
        var fallos = 0
        for ((nombre, r) in malas) {
            val fallidas = Sincronizador(base, paises, Responde(r), reloj(dia)).actualizar(Fuente.entries, forzar = true)
            assertEquals(nombre, Fuente.entries, fallidas)
            assertEquals(nombre, inicial, huella())
            fallos++
            val estados = base.datos().estados()
            assertTrue(estados.all { it.fallos == fallos && it.error.isNotEmpty() && it.hasta > 0 })
            assertTrue(estados.all { it.situacion(dia) == if (fallos < 2) Situacion.OK else Situacion.CAIDA })
        }
    }

    @Test fun unaFuenteCaidaNoBloqueaLasDemas() = runBlocking {
        val banco = """[{},[${paises.lista.joinToString(",") { """{"countryiso3code":"${it.iso}","date":"2030","value":5}""" }}]]"""
        val wiki = "iso,capitalLabel,gobLabel,art\n" + paises.lista.joinToString("\n") { "${it.iso},c,g,a" }
        val red = Responde { if ("worldbank" in it) banco else if ("P122" in it) wiki else throw ErrorHttp(500, "x") }
        val d = LocalDate.of(2027, 3, 1)
        val fallidas = sembrar(red, d).actualizar(Fuente.entries)
        assertEquals(Fuente.entries - Fuente.BASICOS, fallidas)
        assertTrue(base.datos().indicadores().all { it.anio == 2030 })
        assertEquals(Situacion.OK, base.datos().estados().first { it.fuente == "BASICOS" }.situacion(d))
        assertEquals(Situacion.ATRASADA, base.datos().estados().first { it.fuente == "UCDP" }.copy(fallos = 0).situacion(d))
        // Ya está al día: no se vuelve a pedir.
        assertEquals(emptyList<Fuente>(), Sincronizador(base, paises, Responde { error("no debía pedir nada") }, reloj(d)).actualizar(listOf(Fuente.BASICOS)))
    }

    @Test fun unaTransaccionInterrumpidaNoDejaHuecos() = runBlocking {
        sembrar(Responde { "" }, LocalDate.of(2026, 12, 27))
        val antes = huella()
        val x = runCatching { base.transaccion { quitarEventos(); quitarPasos(); error("corte") } }
        assertTrue(x.isFailure)
        assertEquals(antes, huella())
    }

    @Test fun soloSeGuardanLasUltimas20Fichas() = runBlocking {
        val wiki = """{"extract":"texto","content_urls":{"desktop":{"page":"https://x"}}}"""
        sembrar(Responde { "" }, LocalDate.of(2026, 12, 27))
        val abiertos = paises.lista.filter { p -> base.datos().texto(p.iso)?.articulo?.isNotEmpty() == true }.take(30)
        abiertos.forEachIndexed { i, p ->
            val noticias = """{"articles":[{"url":"https://a","title":"${p.ingles} hoy","seendate":"20261226T0","domain":"d","language":"ENGLISH"}]}"""
            val r = Clock.fixed(Instant.ofEpochMilli(1_800_000_000_000 + i * 60_000L), ZoneOffset.UTC)
            assertTrue(Sincronizador(base, paises, Responde { if ("wikipedia" in it) wiki else noticias }, r).abrirFicha(p.iso))
        }
        assertEquals(20, base.datos().paisesConTitulares())
        assertEquals(null, base.datos().resumen(abiertos.first().iso))
        assertEquals("texto", base.datos().resumen(abiertos.last().iso)?.texto)
        // Sin conexión, la ficha conserva lo que tenía.
        val r = Clock.fixed(Instant.ofEpochMilli(1_900_000_000_000), ZoneOffset.UTC)
        assertEquals(false, Sincronizador(base, paises, Responde { if ("wikipedia" in it) "<html>" else throw ErrorHttp(429, "x") }, r).abrirFicha(abiertos.last().iso))
        assertEquals(1, base.datos().titulares(abiertos.last().iso).size)
    }

    /** 400 días de uso con el volumen real: la base no puede crecer. */
    @Test fun en400DiasLaBaseNoCrece() = runBlocking {
        val datos = base.datos()
        val inicio = LocalDate.of(2026, 12, 26)
        sembrar(Responde { "" }, inicio)
        val s = datos.eventos()
        val pasos = datos.pasos()
        val tamanos = ArrayList<Long>()
        var id = 10_000_000
        for (n in 1..400) {
            val d = inicio.plusDays(n.toLong())
            base.transaccion { ponerPrensa(paises.lista.take(215).map { PrensaDia(dia(d), it.iso, 100, 10) }); recortarPrensa(Gdelt.DIAS) }
            if (d.dayOfMonth == 20) {
                val mes = d.minusMonths(1).withDayOfMonth(1)
                val nuevos = List(2300) { i -> s[i].run { Evento(id++, lat, lon, mejor, baja, alta, dia(mes) + i % 28, dia(mes) + i % 28, precision, paisGw, tipo, conflicto, bandoA, bandoB) } }
                val l = Ucdp.combinar(listOf(ArchivoUcdp("x", mes, mes.plusMonths(1).minusDays(1)) to nuevos), datos.eventos(), datos.serie(), listOf("x"))
                base.transaccion { quitarEventos(); ponerEventos(l.eventos); quitarSerie(); ponerSerie(l.serie) }
            }
            if (n % 10 == 0) base.transaccion { quitarPasos(); ponerPasos(pasos.map { it.run { PasoDia(paso, dia + n, total, petroleros, contenedores, graneleros, otros) } }) }
            if (n % 50 == 0) tamanos += listOf("", "-wal", "-shm").sumOf { contexto.getDatabasePath(NOMBRE + it).length() }
        }
        println("RADAR tamaño cada 50 días (KB): ${tamanos.map { it / 1024 }}; filas ${huella()}")
        assertEquals(28, datos.diasPrensa().size)
        assertTrue(datos.serie().map { it.mes }.distinct().size <= 12)
        assertTrue(datos.eventos().let { e -> e.maxOf { it.fin } - e.minOf { it.fin } } < 180)
        assertTrue("ocupa ${tamanos.max()}", tamanos.max() < 30L * 1024 * 1024)
        assertTrue("crece: $tamanos", tamanos.last() <= tamanos.first() * 1.1)
    }

    /** Seis meses de consultas cada hora, con titulares siempre nuevos y canales al máximo. Lo viejo se sustituye. */
    @Test fun lasNoticiasNoSeAcumulan() = runBlocking {
        var ahora = Instant.parse("2027-01-01T00:00:00Z")
        var n = 0
        val largo = "x".repeat(250)
        val red = Responde { url ->
            if ("lemmy" in url) """{"posts":[${(1..30).joinToString(",") { """{"post":{"id":${n++},"name":"Sudan $largo","published":"$ahora"},"counts":{"score":1,"comments":1}}""" }}]}"""
            else "<rss><channel>" + (1..100).joinToString("") { "<item><title>Sudán ${n++} $largo</title><link>https://a/$n</link><pubDate>${java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(ahora.atOffset(ZoneOffset.UTC))}</pubDate></item>" } + "</channel></rss>"
        }
        val tamanos = ArrayList<Long>()
        val maximo = Noticias.POR_CANAL * (Canal.entries.size - 1) + 30
        for (h in 1..180 * 24 / 6) { // Una de cada seis: cada consulta sustituye a la anterior, vaya con el paso que vaya.
            ahora = ahora.plusSeconds(6 * 3600)
            assertEquals(emptyList<Canal>(), Noticias.actualizar(base, paises, red, Clock.fixed(ahora, ZoneOffset.UTC)))
            assertEquals(maximo, base.datos().noticias().size)
            if (h % 60 == 0) tamanos += listOf("", "-wal", "-shm").sumOf { contexto.getDatabasePath(NOMBRE + it).length() }
        }
        println("RADAR noticias, tamaño cada 15 días (KB): ${tamanos.map { it / 1024 }}")
        assertTrue("crece: $tamanos", tamanos.last() <= tamanos.first() * 1.1)
        assertTrue("ocupa ${tamanos.max()}", tamanos.max() < 6L * 1024 * 1024)

        // Sin red se conserva lo último; al volver, lo pasado de 48 horas desaparece.
        val dias = Clock.fixed(ahora.plusSeconds(5 * 86_400), ZoneOffset.UTC)
        assertEquals(Canal.entries.toList(), Noticias.actualizar(base, paises, Responde { throw ErrorHttp(503, "x") }, dias))
        assertEquals(maximo, base.datos().noticias().size)
        val soloUno = Responde { if ("euronews" in it) "<rss><item><title>Mali</title><link>https://a/z</link><pubDate>${java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(ahora.plusSeconds(5 * 86_400).atOffset(ZoneOffset.UTC))}</pubDate></item></rss>" else throw ErrorHttp(503, "x") }
        Noticias.actualizar(base, paises, soloUno, Clock.fixed(ahora.plusSeconds(6 * 86_400), ZoneOffset.UTC))
        assertEquals(listOf("Mali"), base.datos().noticias().map { it.titulo })
    }

    private companion object { const val NOMBRE = "prueba.db" }
}
