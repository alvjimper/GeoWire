package es.radartensiones.ficha

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Tinta
import kotlin.math.roundToInt

/**
 * Barograma: una línea continua desde cero. Al arrastrar el dedo se lee cada valor; al soltar vuelve al último.
 * [antes], a trazos, es la misma serie de hace un año. [lectura] describe un punto; [resumen] es lo que lee TalkBack.
 */
@Composable
fun Barograma(valores: List<Double>, color: Color, inicio: String, fin: String, resumen: String, lectura: @Composable (Int) -> String, modifier: Modifier = Modifier, antes: List<Double>? = null) {
    var tocado by remember(valores) { mutableStateOf<Int?>(null) }
    val i = tocado ?: valores.lastIndex
    val maximo = maxOf(valores.max(), antes?.max() ?: 0.0, 1.0)
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = resumen }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(lectura(i), color = Tinta.Papel, style = Letra.etiqueta)
        Canvas(
            Modifier.fillMaxWidth().height(72.dp)
                .pointerInput(valores) {
                    fun en(x: Float) = (x / size.width * valores.lastIndex).roundToInt().coerceIn(valores.indices)
                    detectHorizontalDragGestures(onDragStart = { tocado = en(it.x) }, onDragEnd = { tocado = null }, onDragCancel = { tocado = null }) { c, _ -> c.consume(); tocado = en(c.position.x) }
                }
                .pointerInput(valores) {
                    detectTapGestures(onPress = { p -> tocado = (p.x / size.width * valores.lastIndex).roundToInt().coerceIn(valores.indices); tryAwaitRelease(); tocado = null })
                },
        ) {
            val borde = 5.dp.toPx()
            fun punto(k: Int, serie: List<Double> = valores) = Offset(borde + (size.width - 2 * borde) * k / valores.lastIndex, (size.height - borde) - (size.height - 2 * borde) * (serie[k] / maximo).toFloat())
            drawLine(Tinta.Costa, Offset(0f, size.height - borde), Offset(size.width, size.height - borde), 1.dp.toPx())
            fun linea(serie: List<Double>) = Path().apply { serie.indices.forEach { k -> punto(k, serie).let { if (k == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
            antes?.let {
                val raya = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx()))
                drawPath(linea(it), Tinta.Bruma, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = raya))
            }
            drawPath(linea(valores), color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val p = punto(i)
            if (tocado != null) drawLine(Tinta.Bruma, Offset(p.x, 0f), Offset(p.x, size.height - borde), 1.dp.toPx())
            drawCircle(Tinta.MarProfundo, 6.dp.toPx(), p)
            drawCircle(color, 4.dp.toPx(), p)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(inicio, color = Tinta.Bruma, style = Letra.etiqueta)
            Text(fin, color = Tinta.Bruma, style = Letra.etiqueta)
        }
    }
}
