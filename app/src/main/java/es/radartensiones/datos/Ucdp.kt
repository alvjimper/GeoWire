package es.radartensiones.datos

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/**
 * Un evento de violencia organizada de UCDP. [precision] es `where_prec`: 1 exacta, 6 solo el país.
 * No es `data class` a propósito: dos eventos con los mismos valores siguen siendo dos.
 */
class EventoUcdp(
    val lat: Double,
    val lon: Double,
    val mejor: Int,
    val baja: Int,
    val alta: Int,
    val inicio: LocalDate,
    val fin: LocalDate,
    val precision: Int,
    val paisGw: Int,
    /** 1 con un Estado, 2 entre grupos no estatales, 3 contra civiles. */
    val tipo: Int = 1,
    /** Solo es único dentro de su [tipo]: UCDP repite números entre tipos distintos. */
    val conflicto: Int = 0,
    val bandoA: String = "",
    val bandoB: String = "",
) {
    /** Los resúmenes nacionales se sitúan en el centro del país: no es un lugar real y no se dibuja. */
    val situable get() = precision <= 5
}

class CopiaUcdp(val version: String, val descargado: LocalDate, val hasta: LocalDate, val eventos: List<EventoUcdp>) {
    @Serializable
    private class Bruto(val version: String, val descargado: String, val hasta: String, val actores: List<String>, val eventos: List<JsonArray>)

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
                        n(9).int, n(10).int, b.actores[n(11).int], b.actores[n(12).int],
                    )
                },
            )
        }
    }
}

/** País según UCDP: [gw] es el código Gleditsch-Ward y [ucdp] el nombre que usa en los actores. */
@Serializable
class PaisUcdp(val gw: Int, val ucdp: String, val nombre: String, val region: String) {
    companion object {
        fun leer(texto: String): List<PaisUcdp> = Json.decodeFromString(texto)
    }
}
