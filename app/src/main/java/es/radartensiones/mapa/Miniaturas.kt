package es.radartensiones.mapa

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import es.radartensiones.calculo.Trama
import es.radartensiones.tema.Tinta

/** La forma real de cada capa, en pequeño: el interruptor ya es la leyenda. */
@Composable
fun Miniatura(capa: Capa, modifier: Modifier) = when (capa) {
    Capa.CONFLICTOS -> Anillos(Tinta.Conflictos, modifier)
    Capa.SANCIONES -> MuestraTrama(Trama.PAIS, modifier)
    Capa.ELECCIONES -> AnilloCita(0.7f, true, modifier)
    Capa.RUTAS -> MuestraRuta(false, modifier)
}

@Composable
fun Anillos(color: Color, modifier: Modifier) = Canvas(modifier) {
    for (i in 0..2) {
        drawCircle(color.copy(alpha = 0.6f + 0.2f * i), radius = size.minDimension / 2 * (1f - i * 0.33f), style = Stroke((1.1f + 0.4f * i).dp.toPx()))
    }
}

@Composable
fun MuestraTrama(t: Trama, modifier: Modifier) = Canvas(modifier.clipToBounds()) {
    drawRect(Tinta.Tierra)
    val paso = (if (t == Trama.PAIS) 6 else 12).dp.toPx()
    val raya = if (t == Trama.SIN_CONFIRMAR) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())) else null
    var x = paso / 2
    while (x < size.width + size.height) {
        drawLine(Tinta.Sanciones, Offset(x, 0f), Offset(x - size.height, size.height), 1.3.dp.toPx(), pathEffect = raya)
        x += paso
    }
    drawRect(Tinta.Costa, style = Stroke(1.dp.toPx()))
}

@Composable
fun AnilloCita(cierre: Float?, exacta: Boolean, modifier: Modifier) = Canvas(modifier) {
    val g = 2.6.dp.toPx()
    val lado = size.minDimension - g
    val raya = if (exacta) null else PathEffect.dashPathEffect(floatArrayOf(g, g))
    drawCircle(Tinta.Elecciones.copy(alpha = 0.3f), lado / 2, style = Stroke(1.dp.toPx()))
    drawArc(Tinta.Elecciones, -90f, 360f * (cierre ?: 1f), false, Offset((size.width - lado) / 2, (size.height - lado) / 2), Size(lado, lado), style = Stroke(g, pathEffect = raya))
}

@Composable
fun MuestraRuta(cae: Boolean, modifier: Modifier) = Canvas(modifier) {
    val curva = Path().apply { moveTo(0f, size.height * 0.75f); quadraticTo(size.width * 0.5f, size.height * 0.25f, size.width, size.height * 0.5f) }
    val g = 2.2.dp.toPx()
    drawPath(curva, Tinta.Rutas, style = Stroke(g, pathEffect = if (cae) PathEffect.dashPathEffect(floatArrayOf(g * 1.6f, g * 1.3f)) else null))
    rombo(cae, Offset(size.width / 2, size.height * 0.45f), size.minDimension * 0.24f)
}

@Composable
fun Rombo(cae: Boolean, modifier: Modifier) = Canvas(modifier) { rombo(cae, center, size.minDimension * 0.34f) }

private fun DrawScope.rombo(cae: Boolean, c: Offset, r: Float) {
    val p = Path().apply { moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close() }
    drawPath(p, if (cae) Tinta.MarProfundo else Tinta.Rutas)
    drawPath(p, if (cae) Tinta.Rutas else Tinta.MarProfundo, style = Stroke(1.6.dp.toPx()))
}

@Composable
fun Lupa(modifier: Modifier) = Canvas(modifier) {
    val g = 2.dp.toPx()
    val r = size.minDimension * 0.36f
    drawCircle(Tinta.Papel, r, Offset(r + g / 2, r + g / 2), style = Stroke(g))
    val d = r + g / 2 + r * 0.71f
    drawLine(Tinta.Papel, Offset(d, d), Offset(size.width, size.height), g * 1.2f)
}
