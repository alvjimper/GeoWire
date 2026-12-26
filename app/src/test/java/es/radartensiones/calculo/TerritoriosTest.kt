package es.radartensiones.calculo

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/** El mapa sigue los territorios que reconoce la ONU, no el control de hecho. */
class TerritoriosTest {
    private val paises = Json.parseToJsonElement(File("src/main/assets/mapa/paises.geojson").readText()).jsonObject.getValue("features").jsonArray.map { f ->
        val g = f.jsonObject.getValue("geometry").jsonObject
        val c = g.getValue("coordinates").jsonArray
        f.jsonObject.getValue("properties").jsonObject.getValue("iso").jsonPrimitive.content to
            if (g.getValue("type").jsonPrimitive.content == "Polygon") listOf(c) else c.map { it.jsonArray }
    }

    private fun dentro(anillo: JsonArray, x: Double, y: Double): Boolean {
        var d = false
        for (i in anillo.indices) {
            val (x1, y1) = anillo[i].jsonArray.map { it.jsonPrimitive.double }
            val (x2, y2) = anillo[(i + 1) % anillo.size].jsonArray.map { it.jsonPrimitive.double }
            if ((y1 > y) != (y2 > y) && x < (x2 - x1) * (y - y1) / (y2 - y1) + x1) d = !d
        }
        return d
    }

    private fun de(lat: Double, lon: Double) = paises.filter { (_, p) -> p.any { dentro(it[0].jsonArray, lon, lat) } }.map { it.first }

    @Test fun `el resumen de Israel no da a Jerusalen por capital`() {
        val t = "Israel es un Estado. Limita con Siria. La capital —con reconocimiento limitado— es Jerusalén. Tel Aviv es su centro económico."
        assertEquals("Israel es un Estado. Limita con Siria. Tel Aviv es su centro económico.", es.radartensiones.ficha.sinCapital(t))
    }

    @Test fun `cada ciudad cae en el territorio que reconoce la ONU`() {
        for ((iso, lugares) in mapOf(
            "ESH" to listOf(27.15 to -13.2, 26.74 to -11.67, 26.16 to -10.57), // El Aaiún, Smara, Tifariti
            "MAR" to listOf(34.02 to -6.83, 28.99 to -10.06), // Rabat, Guelmim
            "PSE" to listOf(31.785 to 35.235, 31.53 to 35.1, 32.46 to 35.3, 31.86 to 35.45, 31.5 to 34.46), // Jerusalén Este, Hebrón, Yenín, Jericó, Gaza
            "ISR" to listOf(32.08 to 34.8, 32.79 to 35.5, 31.25 to 34.79), // Tel Aviv, Tiberíades, Beerseba
            "SYR" to listOf(33.27 to 35.77, 33.12 to 35.82), // Majdal Shams y Quneitra, en el Golán
            "UKR" to listOf(44.95 to 34.1, 48.0 to 37.8), "CYP" to listOf(35.33 to 33.32, 34.7 to 33.0), "SOM" to listOf(9.56 to 44.06, 2.05 to 45.3),
            "COM" to listOf(-12.82 to 45.15), "MUS" to listOf(-20.3 to 57.55), // Mayotte
        )) for ((lat, lon) in lugares) assertEquals("$lat, $lon", listOf(iso), de(lat, lon))
    }
}
