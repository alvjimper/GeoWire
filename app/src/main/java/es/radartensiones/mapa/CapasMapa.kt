package es.radartensiones.mapa

import android.graphics.RectF
import es.radartensiones.calculo.Familia
import es.radartensiones.calculo.Familias
import es.radartensiones.calculo.Isobaras
import es.radartensiones.calculo.Ventana
import es.radartensiones.datos.EventoUcdp
import es.radartensiones.datos.PaisUcdp
import es.radartensiones.tema.Tinta
import java.util.Locale
import kotlinx.coroutines.delay
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.expressions.Expression.eq
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.switchCase
import org.maplibre.android.style.expressions.Expression.toColor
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
import org.maplibre.android.style.layers.PropertyFactory.lineSortKey
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource

/** Lo que la capa de conflictos necesita dibujar: las cifras de cada familia y su GeoJSON. */
class DatosConflictos(val familias: List<Familia>, val isobaras: String, val puntos: String)

fun prepararConflictos(eventos: List<EventoUcdp>, ventana: Ventana, paises: List<PaisUcdp>): DatosConflictos {
    val familias = Familias.agrupar(eventos, ventana, paises)
    return DatosConflictos(
        familias = familias,
        isobaras = coleccion(
            familias.asSequence().flatMap { f ->
                Isobaras.calcular(f.eventos, ventana).asSequence().map { c ->
                    val puntos = c.puntos.joinToString(",") { "[${n(it.lon)},${n(it.lat)}]" }
                    rasgo("""{"type":"LineString","coordinates":[$puntos]}""", """"nivel":${c.nivel},${f.props()}""")
                }
            },
        ),
        puntos = coleccion(
            familias.asSequence().flatMap { f ->
                f.eventos.asSequence().filter { it.situable }.map { e ->
                    rasgo("""{"type":"Point","coordinates":[${e.lon},${e.lat}]}""", """"muertes":${n(ventana.muertes(e))},${f.props()}""")
                }
            },
        ),
    )
}

private fun Familia.props() = """"familia":$id,"color":"${Tinta.hexFamilia(color)}""""
private fun n(x: Double) = String.format(Locale.ROOT, "%.3f", x)
internal fun rasgo(geometria: String, props: String) =
    """{"type":"Feature","properties":{$props},"geometry":$geometria}"""
internal const val VACIO = """{"type":"FeatureCollection","features":[]}"""
internal fun coleccion(rasgos: Sequence<String>) =
    rasgos.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}")

object CapaConflictos {
    private const val DEBAJO_DE = "mares"
    private const val DURACION_MS = 900L
    private val ultimo = Isobaras.NIVELES.lastIndex

    private fun id(nivel: Int) = "isobara-$nivel"
    val capas = (0..ultimo).map(::id) + "eventos"

    /** De cerca mandan los eventos: las curvas se retiran a un segundo plano. */
    private fun opacidad(nivel: Int, elegida: Int?) = (0.5f + 0.5f * nivel / ultimo).let {
        interpolate(linear(), zoom(), stop(3.6, segun(elegida, it)), stop(4.8, segun(elegida, it * 0.35f)))
    }

    private fun opacidadPuntos(valor: Float, elegida: Int?) =
        interpolate(linear(), zoom(), stop(3.8, literal(0f)), stop(4.4, segun(elegida, valor)))

    /** Con una familia elegida, las demás quedan casi apagadas. */
    private fun segun(elegida: Int?, valor: Float): Expression =
        if (elegida == null) literal(valor)
        else switchCase(eq(get("familia"), literal(elegida)), literal(valor), literal(valor * 0.16f))

    /** Crea las capas vacías. Los datos llegan después y se cambian sin tocar el orden. */
    fun crear(estilo: Style) {
        estilo.addSource(GeoJsonSource("isobaras", VACIO, GeoJsonOptions().withTolerance(0.2f)))
        estilo.addSource(GeoJsonSource("eventos", VACIO))
        estilo.addLayerBelow(
            CircleLayer("eventos", "eventos").apply {
                minZoom = 3.8f
                setProperties(
                    circleColor(toColor(get("color"))),
                    circleStrokeColor(toColor(get("color"))),
                    circleOpacity(opacidadPuntos(0.35f, null)),
                    circleStrokeOpacity(opacidadPuntos(0.9f, null)),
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
                        lineColor(toColor(get("color"))),
                        // Lo gris, debajo de los conflictos con color.
                        lineSortKey(get("familia")),
                        lineJoin(Property.LINE_JOIN_ROUND),
                        lineWidth(interpolate(linear(), zoom(), stop(1, ancho), stop(5, ancho * 1.5f))),
                        lineOpacity(0f),
                    )
                },
                DEBAJO_DE,
            )
        }
    }

    fun poner(estilo: Style, datos: DatosConflictos) {
        estilo.getSourceAs<GeoJsonSource>("isobaras")?.setGeoJson(datos.isobaras)
        estilo.getSourceAs<GeoJsonSource>("eventos")?.setGeoJson(datos.puntos)
    }

    /** Dibuja las curvas una sola vez, de dentro hacia fuera, en 900 ms. */
    suspend fun revelar(estilo: Style) {
        val fundido = DURACION_MS * 2 / 5
        val paso = (DURACION_MS - fundido) / ultimo
        for (nivel in ultimo downTo 0) {
            if (!estilo.isFullyLoaded) return
            (estilo.getLayer(id(nivel)) as? LineLayer)?.apply {
                lineOpacityTransition = TransitionOptions(fundido, 0)
                setProperties(lineOpacity(opacidad(nivel, null)))
            }
            if (nivel > 0) delay(paso)
        }
    }

    fun destacar(estilo: Style, elegida: Int?) {
        if (!estilo.isFullyLoaded) return
        for (nivel in 0..ultimo) {
            (estilo.getLayer(id(nivel)) as? LineLayer)?.apply {
                lineOpacityTransition = TransitionOptions(180, 0)
                setProperties(lineOpacity(opacidad(nivel, elegida)))
            }
        }
        (estilo.getLayer("eventos") as? CircleLayer)?.setProperties(
            circleOpacity(opacidadPuntos(0.35f, elegida)),
            circleStrokeOpacity(opacidadPuntos(0.9f, elegida)),
        )
    }

    /** Familia bajo el dedo: manda un evento visible y, si no lo hay, la curva más interior. */
    fun familiaEn(mapa: MapLibreMap, x: Float, y: Float, margen: Float): Int? {
        val zona = RectF(x - margen, y - margen, x + margen, y + margen)
        fun buscar(vararg capas: String) = mapa.queryRenderedFeatures(zona, *capas)
        val rasgo = (if (mapa.cameraPosition.zoom >= 4.0) buscar("eventos") else emptyList())
            .maxByOrNull { it.getNumberProperty("muertes").toDouble() }
            ?: buscar(*Array(ultimo + 1, ::id)).maxByOrNull { it.getNumberProperty("nivel").toInt() }
        return rasgo?.getNumberProperty("familia")?.toInt()
    }
}
