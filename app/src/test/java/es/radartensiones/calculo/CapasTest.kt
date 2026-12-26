package es.radartensiones.calculo

import es.radartensiones.datos.Eleccion
import es.radartensiones.datos.PasoDia
import es.radartensiones.datos.Real
import es.radartensiones.datos.dia
import java.io.File
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CapasTest {
    private val hoy = LocalDate.of(2026, 12, 26)
    private val json = Json { ignoreUnknownKeys = true }
    private val regimenes = json.decodeFromString<List<Regimen>>(File("src/main/assets/datos/regimenes.json").readText())

    @Test fun `la trama distingue pais, personas y sin confirmar`() {
        val s = sancionados(regimenes, hoy).associate { it.iso to it.trama }
        assertEquals(27, s.size)
        assertEquals(Trama.PAIS, s["RUS"]); assertEquals(Trama.PERSONAS, s["UKR"]); assertEquals(Trama.PERSONAS, s["LBN"])
        assertFalse(Trama.SIN_CONFIRMAR in s.values)
    }

    @Test fun `un regimen caducado deja de darse por vigente`() {
        val s = sancionados(regimenes, LocalDate.of(2027, 1, 11)).associate { it.iso to it.trama }
        assertEquals(Trama.SIN_CONFIRMAR, s["VEN"]); assertEquals(Trama.PERSONAS, s["GTM"])
        // Irán tiene tres: basta con que quede uno en vigor.
        assertEquals(Trama.PAIS, sancionados(regimenes, LocalDate.of(2028, 1, 1)).first { it.iso == "IRN" }.trama)
    }

    private fun e(iso: String, f: String, certeza: String = "dia") = Eleccion("$iso$f", iso, "presidenciales", dia(f), certeza, "")

    @Test fun `las citas se ordenan y solo las fechas concretas cuentan dias`() {
        val c = citas(listOf(e("AAA", "2027-01-01", "anio"), e("BBB", "2027-12-26"), e("CCC", "2026-12-26"), e("DDD", "2026-12-01", "mes"), e("EEE", "2026-12-25"), e("FFF", "2027-12-27")), hoy)
        assertEquals(listOf("DDD", "CCC", "BBB", "AAA"), c.map { it.eleccion.iso })
        assertEquals(listOf(null, 0, 365, null), c.map { it.dias })
        assertEquals(listOf(null, 1f, 0f, null), c.map { it.cierre })
    }

    @Test fun `el ultimo dia de un mes lejano se trata como mes`() {
        val c = citas(listOf(e("NPL", "2027-11-30"), e("AAA", "2027-01-31"), e("KEN", "2027-08-10")), hoy).associate { it.eleccion.iso to it.eleccion.certeza }
        assertEquals(mapOf("NPL" to "mes", "AAA" to "dia", "KEN" to "dia"), c)
    }

    private fun serie(valor: (Int) -> Int) = (0 until 400).map { PasoDia("p", 21000 - it, valor(it), 0, 0, 0, 0) }

    @Test fun `el trafico cae solo si la bajada dura cuatro semanas`() {
        assertTrue(traficos(serie { if (it < 28) 50 else 100 }).getValue("p").cae)
        val semanaMala = traficos(serie { if (it < 7) 50 else 100 }).getValue("p")
        assertFalse(semanaMala.cae); assertEquals(-50.0, semanaMala.cambio!!, 1e-9)
        val pocos = traficos(serie { if (it < 28) 1 else 4 }).getValue("p")
        assertFalse(pocos.cae); assertNull(pocos.cambio)
        assertTrue(traficos(serie { 10 }.filterNot { it.dia == 20998 }).isEmpty())
    }

    @Test fun `con los datos reales caen Ormuz, Bosforo y Kerch`() {
        val t = traficos(Real.semilla.pasos)
        assertEquals(28, t.size)
        assertEquals(setOf("chokepoint3", "chokepoint6", "chokepoint28"), t.filterValues { it.cae }.keys)
    }

    @Test fun `cada ruta apunta a un paso con datos y cada capa a un pais con rotulo`() {
        val pasos = json.decodeFromString<List<Paso>>(File("src/main/assets/datos/pasos.json").readText()).map { it.id }.toSet()
        fun props(f: String, k: String) = Json.parseToJsonElement(File("src/main/assets/mapa/$f").readText()).jsonObject.getValue("features").jsonArray
            .map { it.jsonObject.getValue("properties").jsonObject.getValue(k).jsonPrimitive.content }.toSet()
        assertEquals(Real.semilla.pasos.map { it.paso }.toSet(), pasos)
        assertTrue(pasos.containsAll(props("rutas.geojson", "paso")))
        val rotulos = props("rotulos.geojson", "iso")
        assertTrue(rotulos.containsAll(Real.semilla.elecciones.map { it.iso } + regimenes.map { it.iso }))
    }
}
