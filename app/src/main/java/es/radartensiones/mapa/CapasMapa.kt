package es.radartensiones.mapa

import es.radartensiones.calculo.Curva
import es.radartensiones.calculo.Isobaras
import es.radartensiones.calculo.Ventana
import es.radartensiones.datos.EventoUcdp
import java.util.Locale
import kotlinx.coroutines.delay
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.eq
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.zoom
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource

/** Lo que la capa de conflictos necesita dibujar, ya en GeoJSON. */
class DatosConflictos(val isobaras: String, val puntos: String)

fun prepararConflictos(eventos: List<EventoUcdp>, ventana: Ventana) = DatosConflictos(
    isobaras = Isobaras.calcular(eventos, ventana).aGeoJson(),
    puntos = coleccion(
        eventos.asSequence().filter { it.situable }.mapNotNull { e ->
            val muertes = ventana.muertes(e)
            if (muertes <= 0) null
            else rasgo("""{"type":"Point","coordinates":[${e.lon},${e.lat}]}""", """"muertes":${n(muertes)}""")
        },
    ),
)

private fun n(x: Double) = String.format(Locale.ROOT, "%.3f", x)
private fun rasgo(geometria: String, props: String) =
    """{"type":"Feature","properties":{$props},"geometry":$geometria}"""
private fun coleccion(rasgos: Sequence<String>) =
    rasgos.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}")

private fun List<Curva>.aGeoJson() = coleccion(
    asSequence().map { c ->
        val puntos = c.puntos.joinToString(",") { "[${n(it.lon)},${n(it.lat)}]" }
        rasgo("""{"type":"LineString","coordinates":[$puntos]}""", """"nivel":${c.nivel}""")
    },
)

object CapaConflictos {
    private const val MAGENTA = "#FF6B93"
    private const val DEBAJO_DE = "mares"
    private const val DURACION_MS = 900L
    private val ultimo = Isobaras.NIVELES.lastIndex

    private fun id(nivel: Int) = "isobara-$nivel"

    /** De cerca mandan los eventos: las curvas se retiran a un segundo plano. */
    private fun opacidad(nivel: Int) = (0.5f + 0.5f * nivel / ultimo).let {
        interpolate(linear(), zoom(), stop(3.6, it), stop(4.8, it * 0.35f))
    }

    fun anadir(estilo: Style, datos: DatosConflictos, visible: Boolean) {
        estilo.addSource(GeoJsonSource("isobaras", datos.isobaras, GeoJsonOptions().withTolerance(0.2f)))
        estilo.addSource(GeoJsonSource("eventos", datos.puntos))
        estilo.addLayerBelow(
            CircleLayer("eventos", "eventos").apply {
                minZoom = 3.8f
                setProperties(
                    circleColor(MAGENTA),
                    circleStrokeColor(MAGENTA),
                    circleOpacity(interpolate(linear(), zoom(), stop(3.8, 0f), stop(4.4, 0.35f))),
                    circleStrokeOpacity(interpolate(linear(), zoom(), stop(3.8, 0f), stop(4.4, 0.9f))),
                    circleStrokeWidth(0.8f),
                    circleRadius(
                        interpolate(
                            linear(), get("muertes"),
                            stop(1, 2.2f), stop(10, 4.5f), stop(50, 8f), stop(250, 14f), stop(1000, 22f),
                        ),
                    ),
                )
            },
            DEBAJO_DE,
        )
        for (nivel in 0..ultimo) {
            val ancho = 0.9f + 0.22f * nivel
            estilo.addLayerBelow(
                LineLayer(id(nivel), "isobaras").apply {
                    setFilter(eq(get("nivel"), literal(nivel)))
                    setProperties(
                        lineColor(MAGENTA),
                        lineJoin(Property.LINE_JOIN_ROUND),
                        lineWidth(interpolate(linear(), zoom(), stop(1, ancho), stop(5, ancho * 1.5f))),
                        if (visible) lineOpacity(opacidad(nivel)) else lineOpacity(0f),
                    )
                },
                DEBAJO_DE,
            )
        }
    }

    /** Dibuja las curvas una sola vez, de dentro hacia fuera, en 900 ms. */
    suspend fun revelar(estilo: Style) {
        val fundido = DURACION_MS * 2 / 5
        val paso = (DURACION_MS - fundido) / ultimo
        for (nivel in ultimo downTo 0) {
            if (!estilo.isFullyLoaded) return
            (estilo.getLayer(id(nivel)) as? LineLayer)?.apply {
                lineOpacityTransition = TransitionOptions(fundido, 0)
                setProperties(lineOpacity(opacidad(nivel)))
            }
            if (nivel > 0) delay(paso)
        }
    }
}
