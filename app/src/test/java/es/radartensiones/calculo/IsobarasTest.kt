package es.radartensiones.calculo

import es.radartensiones.datos.CopiaUcdp
import es.radartensiones.datos.EventoUcdp
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IsobarasTest {
    private val hasta = LocalDate.of(2026, 11, 30)
    private val ventana = Ventana.de90Dias(hasta)

    private fun evento(
        lat: Double, lon: Double, muertes: Int = 50, precision: Int = 1,
        inicio: LocalDate = hasta, fin: LocalDate = inicio,
    ) = EventoUcdp(lat, lon, muertes, muertes, muertes, inicio, fin, precision, 1)

    private fun km(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = Math.toRadians(1.0)
        val a = sin((lat2 - lat1) * r / 2).pow(2) +
            cos(lat1 * r) * cos(lat2 * r) * sin((lon2 - lon1) * r / 2).pow(2)
        return 2 * 6371 * asin(sqrt(a))
    }

    private fun foco(lat: Double, lon: Double, n: Int = 40) = List(n) { evento(lat, lon) }

    @Test fun `la ventana abarca noventa dias e incluye ambos extremos`() {
        assertEquals(LocalDate.of(2026, 9, 2), ventana.desde)
        assertEquals(90, ventana.dias)
    }

    @Test fun `sin eventos no hay curvas`() {
        assertTrue(Isobaras.calcular(emptyList(), ventana).isEmpty())
    }

    @Test fun `un foco da anillos cerrados y los niveles altos quedan dentro`() {
        val curvas = Isobaras.calcular(foco(10.0, 20.0), ventana)
        assertTrue(curvas.size >= 3)
        curvas.forEach { assertEquals(it.puntos.first(), it.puntos.last()) }
        val radios = curvas.sortedBy { it.nivel }.map { c -> c.puntos.maxOf { km(10.0, 20.0, it.lat, it.lon) } }
        assertEquals(radios.sortedDescending(), radios)
    }

    @Test fun `los anillos son redondos sobre la esfera tambien cerca del polo`() {
        for (lat in listOf(0.0, 45.0, 65.0)) {
            val exterior = Isobaras.calcular(foco(lat, 20.0), ventana).minBy { it.nivel }
            val radios = exterior.puntos.map { km(lat, 20.0, it.lat, it.lon) }
            assertTrue("lat $lat: ${radios.min()}-${radios.max()}", radios.max() / radios.min() < 1.06)
        }
    }

    @Test fun `un evento situado solo en el centro del pais no dibuja foco`() {
        val resumen = List(40) { evento(49.0, 32.0, muertes = 5000, precision = 6) }
        assertTrue(Isobaras.calcular(resumen, ventana).isEmpty())
    }

    @Test fun `las muertes de un evento largo se reparten por dias`() {
        val largo = evento(0.0, 0.0, 100, inicio = ventana.desde.minusDays(5), fin = ventana.desde.plusDays(4))
        assertEquals(50.0, ventana.muertes(largo), 1e-9)
        assertEquals(0.0, ventana.muertes(evento(0.0, 0.0, inicio = ventana.desde.minusDays(1))), 0.0)
    }

    @Test fun `un foco sobre el antimeridiano aparece a ambos lados`() {
        val curvas = Isobaras.calcular(foco(0.0, 179.9), ventana)
        assertTrue(curvas.any { c -> c.puntos.all { it.lon > 170 } })
        assertTrue(curvas.any { c -> c.puntos.all { it.lon < -170 } })
    }

    @Test fun `los datos reales producen curvas en todos los niveles`() {
        val copia = CopiaUcdp.leer(File("src/main/assets/datos/ucdp.json").readText())
        val t = System.nanoTime()
        val curvas = Isobaras.calcular(copia.eventos, Ventana.de90Dias(copia.hasta))
        println("ISOBARAS ${curvas.size} curvas, ${curvas.sumOf { it.puntos.size }} puntos, ${(System.nanoTime() - t) / 1_000_000} ms")
        curvas.groupBy { it.nivel }.forEach { (n, c) ->
            val g = c.maxBy { it.puntos.size }.puntos
            println("NIVEL $n: ${c.size}; mayor hacia ${g.map { it.lat }.average().toInt()}, ${g.map { it.lon }.average().toInt()}")
        }
        assertEquals(Isobaras.NIVELES.size, curvas.map { it.nivel }.distinct().size)
        assertTrue(curvas.all { c -> c.puntos.all { abs(it.lon) <= 180.0 && abs(it.lat) < 85 } })
    }
}
