package es.radartensiones.calculo

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.tan

private fun latitud(y: Double) = Math.toDegrees(2 * atan(exp(y * 2 * PI)) - PI / 2)

/** Latitud que debe quedar en el centro de la pantalla para que [lat] se vea [dp] más arriba. */
fun bajo(lat: Double, zoom: Double, dp: Float): Double = latitud(mercator(lat) - dp / (512 * 2.0.pow(zoom)))

private fun mercator(lat: Double) = ln(tan(PI / 4 + Math.toRadians(lat) / 2)) / (2 * PI)

/** Centro y zoom para que [marco] (oeste, sur, este, norte) quepa en [ancho] por [alto] dp, con algo de aire y bajo [cabecera] dp. */
fun encajar(marco: List<Double>, ancho: Float, alto: Float, cabecera: Float): Triple<Double, Double, Double> {
    val (o, s, e, n) = marco
    val abajo = mercator(s.coerceAtLeast(-85.0))
    val arriba = mercator(n.coerceAtMost(85.0))
    // A zoom z el mundo mide 512 · 2^z dp.
    val zoom = log2(minOf(ancho / ((e - o) / 360), alto / (arriba - abajo)) / 512) - 0.3
    // Muy al norte, el mapa se acaba antes que la pantalla y la cámara no podría centrarse.
    val minimo = log2((cabecera + alto / 2) / ((0.5 - (abajo + arriba) / 2) * 512)) + 0.05
    return Triple(latitud((abajo + arriba) / 2), (o + e) / 2, zoom.coerceIn(minimo.coerceIn(1.2, 6.0), 6.0))
}
