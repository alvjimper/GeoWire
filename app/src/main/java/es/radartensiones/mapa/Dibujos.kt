package es.radartensiones.mapa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import es.radartensiones.R
import es.radartensiones.calculo.Cita
import es.radartensiones.calculo.Trama
import es.radartensiones.tema.Tinta
import java.time.format.DateTimeFormatter

/** Imágenes que el mapa necesita como mapa de bits: tramas, rombos y anillos. */
class Dibujos(contexto: Context) {
    private val metricas = contexto.resources.displayMetrics
    private val dp = metricas.density
    private val letra = ResourcesCompat.getFont(contexto, R.font.archivo)

    private fun lienzo(ladoDp: Float, pintar: Canvas.(Float) -> Unit): Bitmap {
        val lado = Math.round(ladoDp * dp)
        return Bitmap.createBitmap(metricas, lado, lado, Bitmap.Config.ARGB_8888).also { Canvas(it).pintar(lado.toFloat()) }
    }

    private fun trazo(color: Color, grosorDp: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb(); style = Paint.Style.STROKE; strokeWidth = grosorDp * dp
    }

    /** Baldosa de rayas diagonales que casa consigo misma por los cuatro lados. */
    fun trama(t: Trama): Bitmap = lienzo(if (t == Trama.PAIS) 6f else 16f) { l ->
        val p = trazo(Tinta.Sanciones, if (t == Trama.PAIS) 1.3f else 1.1f)
        if (t == Trama.SIN_CONFIRMAR) {
            drawLine(l * 0.3f, l * 0.7f, l * 0.7f, l * 0.3f, p)
        } else {
            for (d in -1..1) drawLine(d * l - l, l * 2, d * l + l * 2, -l, p)
        }
    }

    /** Relleno si el paso funciona como siempre; hueco si su tráfico ha caído. */
    fun rombo(cae: Boolean): Bitmap = lienzo(16f) { l ->
        val m = 2f * dp
        val rombo = Path().apply { moveTo(l / 2, m); lineTo(l - m, l / 2); lineTo(l / 2, l - m); lineTo(m, l / 2); close() }
        drawPath(rombo, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (if (cae) Tinta.MarProfundo else Tinta.Rutas).toArgb() })
        drawPath(rombo, trazo(if (cae) Tinta.Rutas else Tinta.MarProfundo, if (cae) 1.8f else 1f))
    }

    fun anillo(c: Cita): Bitmap = lienzo(30f) { l ->
        val r = l / 2 - 2f * dp
        drawCircle(l / 2, l / 2, l / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Tinta.MarProfundo.toArgb() })
        drawCircle(l / 2, l / 2, r, trazo(Tinta.Elecciones.copy(alpha = 0.3f), 1f))
        val arco = trazo(Tinta.Elecciones, 2.6f)
        if (!c.exacta) arco.pathEffect = DashPathEffect(floatArrayOf(2.6f * dp, 2.6f * dp), 0f)
        drawArc(l / 2 - r, l / 2 - r, l / 2 + r, l / 2 + r, -90f, 360f * (c.cierre ?: 1f), false, arco)
        val texto = c.enAnillo()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = letra; fontVariationSettings = "'wght' 600, 'wdth' 80"; textAlign = Paint.Align.CENTER
            color = Tinta.Papel.toArgb(); textSize = (if (texto.length > 3) 9.5f else 11.5f) * dp
        }
        drawText(texto, l / 2, l / 2 - (p.ascent() + p.descent()) / 2, p)
    }
}

private val MES = DateTimeFormatter.ofPattern("MMM", ESPANOL)

/** Días que faltan o, si no hay día fijado, el mes o el año. */
fun Cita.enAnillo(): String = when {
    dias == 0 -> "hoy"
    dias != null -> if (exacta) "$dias" else "~$dias"
    eleccion.certeza == "mes" -> MES.format(fecha).take(3)
    else -> "${fecha.year}"
}
