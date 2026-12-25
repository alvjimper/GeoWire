package es.radartensiones.datos

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/** Un evento de violencia organizada de UCDP. [precision] es `where_prec`: 1 exacta, 6 solo el país. */
data class EventoUcdp(
    val lat: Double,
    val lon: Double,
    val mejor: Int,
    val baja: Int,
    val alta: Int,
    val inicio: LocalDate,
    val fin: LocalDate,
    val precision: Int,
    val paisGw: Int,
) {
    /** Los resúmenes nacionales se sitúan en el centro del país: no es un lugar real y no se dibuja. */
    val situable get() = precision <= 5
}

class CopiaUcdp(val version: String, val descargado: LocalDate, val hasta: LocalDate, val eventos: List<EventoUcdp>) {
    @Serializable
    private class Bruto(val version: String, val descargado: String, val hasta: String, val eventos: List<JsonArray>)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun leer(texto: String): CopiaUcdp {
            val b = json.decodeFromString<Bruto>(texto)
            return CopiaUcdp(
                b.version, LocalDate.parse(b.descargado), LocalDate.parse(b.hasta),
                b.eventos.map { f ->
                    fun n(i: Int) = f[i].jsonPrimitive
                    EventoUcdp(
                        n(0).double, n(1).double, n(2).int, n(3).int, n(4).int,
                        LocalDate.parse(n(5).content), LocalDate.parse(n(6).content), n(7).int, n(8).int,
                    )
                },
            )
        }
    }
}
