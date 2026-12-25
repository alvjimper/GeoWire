@file:OptIn(ExperimentalTextApi::class)

package es.radartensiones.tema

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import es.radartensiones.R

private fun archivo(ancho: Float, peso: Int) = FontFamily(
    Font(
        R.font.archivo,
        weight = FontWeight(peso),
        variationSettings = FontVariation.Settings(FontVariation.weight(peso), FontVariation.width(ancho)),
    ),
)

/** Archivo variable: ancha para nombres, normal para leer, estrecha para cifras y etiquetas. */
object Letra {
    val titulo = TextStyle(fontFamily = archivo(118f, 620), fontWeight = FontWeight(620), fontSize = 20.sp, lineHeight = 26.sp)
    val lectura = TextStyle(fontFamily = archivo(100f, 400), fontWeight = FontWeight(400), fontSize = 15.sp, lineHeight = 22.sp)
    val etiqueta = TextStyle(fontFamily = archivo(84f, 480), fontWeight = FontWeight(480), fontSize = 14.sp, lineHeight = 19.sp, fontFeatureSettings = "tnum")
}
