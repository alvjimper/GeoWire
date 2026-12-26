package es.radartensiones.tema

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.toColorInt

/** Cada color tiene un significado fijo. [papel] es la tinta del texto: clara de noche y oscura de día. */
class Paleta(
    val marProfundo: Color, val tierra: Color, val costa: Color, val papel: Color, val bruma: Color,
    val conflictos: Color, val sanciones: Color, val elecciones: Color, val rutas: Color,
)

/** Carta náutica nocturna, la principal. */
val NOCHE = Paleta(
    Color(0xFF0B2230), Color(0xFF17394A), Color(0xFF4A7689), Color(0xFFE8F0EE), Color(0xFF9DB6BF),
    Color(0xFFFF6B93), Color(0xFFF2BC57), Color(0xFF9CC3FF), Color(0xFF62D6B8),
)

/** Carta náutica de papel: agua muy clara, tierra ante y las mismas tintas oscurecidas. */
val DIA = Paleta(
    Color(0xFFDCEAF0), Color(0xFFEFE3C8), Color(0xFF8A7650), Color(0xFF17303B), Color(0xFF48606B),
    Color(0xFFB8124F), Color(0xFF865400), Color(0xFF1F55A8), Color(0xFF0A6A56),
)

/**
 * Color de día de cada familia de conflictos, por su color de noche. Calculados con el mismo tono, salvo el de Israel, que se confundía con la costa: contraste de 3 o más
 * sobre mar y tierra, y separados al menos 9 entre sí (OKLab ×100).
 */
val FAMILIAS_DIA = mapOf(
    "#04B0A1" to "#00899A", "#F87F99" to "#CC4F6E", "#E0A4EE" to "#906BC0", "#E9D919" to "#7D7000", "#D2A408" to "#6E4E26", "#62EAFD" to "#094C61",
    "#E377FB" to "#AE26AC", "#A3E9A2" to "#126F4B", "#A182E9" to "#552D7C", "#7ADA3D" to "#224808", "#6BAD48" to "#468B16", "#E1773B" to "#901306",
    "#9DB6BF" to "#7E7E84",
)

/** La paleta en uso. La fija `MainActivity` según el modo del sistema, que recrea la pantalla al cambiar. */
object Tinta {
    var dia by mutableStateOf(false)
    private val p get() = if (dia) DIA else NOCHE
    val MarProfundo get() = p.marProfundo
    val Tierra get() = p.tierra
    val Costa get() = p.costa
    val Papel get() = p.papel
    val Bruma get() = p.bruma
    val Conflictos get() = p.conflictos
    val Sanciones get() = p.sanciones
    val Elecciones get() = p.elecciones
    val Rutas get() = p.rutas

    fun hexFamilia(noche: String) = if (dia) FAMILIAS_DIA.getValue(noche) else noche
    fun familia(noche: String) = Color(hexFamilia(noche).toColorInt())
}

fun Color.hex(): String = "#%06X".format(toArgb() and 0xFFFFFF)
