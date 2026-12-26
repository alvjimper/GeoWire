package es.radartensiones.mapa

import android.graphics.RectF
import es.radartensiones.calculo.Cita
import es.radartensiones.calculo.Paso
import es.radartensiones.calculo.Sancionado
import es.radartensiones.calculo.Trafico
import es.radartensiones.calculo.Trama
import es.radartensiones.tema.Tinta
import es.radartensiones.tema.hex
import java.io.Serializable
import java.net.URI
import kotlin.math.sqrt
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.expressions.Expression.all
import org.maplibre.android.style.expressions.Expression.eq
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.match
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.zoom
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.fillAntialias
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.fillPattern
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconOffset
import org.maplibre.android.style.layers.PropertyFactory.iconPadding
import org.maplibre.android.style.layers.PropertyFactory.iconSize
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.symbolSortKey
import org.maplibre.android.style.layers.PropertyFactory.visibility
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource

enum class Capa { CONFLICTOS, SANCIONES, ELECCIONES, RUTAS }

/** Lo que se ha tocado. Con [capa] nula es un país; si no, una familia de conflictos o un paso marítimo. */
data class Seleccion(val capa: Capa?, val clave: String) : Serializable

class PasoConTrafico(val paso: Paso, val trafico: Trafico?)

/** [marco]: oeste, sur, este y norte de lo principal del país. */
class Lugar(val lat: Double, val lon: Double, val rango: Int, val marco: List<Double>)

/** [lugares]: punto e importancia del rótulo de cada país. */
class DatosCapas(val sanciones: List<Sancionado>, val citas: List<Cita>, val pasos: List<PasoConTrafico>, val lugares: Map<String, Lugar>)

private val RUTAS = listOf("rutas", "rutas-caida", "pasos", "pasos-menores")
private fun idTrama(t: Trama) = "sanciones-${t.name.lowercase()}"
private fun ninguno(clave: String) = eq(get(clave), literal(""))
private fun alguno(clave: String, valores: Collection<String>): Expression =
    if (valores.isEmpty()) ninguno(clave) else match(get(clave), literal(false), *valores.map { stop(it, literal(true)) }.toTypedArray())

/**
 * De abajo arriba: rutas (bajo la tierra, así nunca la pisan), tramas, curvas, pasos y anillos.
 * Se crean vacías y en este orden; los datos llegan después.
 */
fun crearCapas(estilo: Style, dibujos: Dibujos) {
    estilo.addSource(GeoJsonSource("rutas", URI("asset://mapa/rutas.geojson")))
    estilo.addSource(GeoJsonSource("pasos", VACIO))
    estilo.addSource(GeoJsonSource("citas", VACIO))
    for (cae in listOf(false, true)) {
        estilo.addImage("rombo-$cae", dibujos.rombo(cae))
        estilo.addLayerBelow(
            LineLayer(if (cae) "rutas-caida" else "rutas", "rutas").apply {
                setFilter(ninguno("paso"))
                setProperties(lineColor(Tinta.Rutas.hex()), lineOpacity(0.8f), lineJoin(Property.LINE_JOIN_ROUND))
                if (cae) setProperties(lineDasharray(arrayOf(2f, 1.6f)))
            },
            "tierra",
        )
    }
    for (t in Trama.entries) {
        estilo.addImage(idTrama(t), dibujos.trama(t))
        estilo.addLayerAbove(
            FillLayer(idTrama(t), "paises").apply { setFilter(ninguno("iso")); setProperties(fillPattern(idTrama(t)), fillOpacity(if (t == Trama.PAIS) 0.5f else 0.7f)) },
            "tierra",
        )
    }
    CapaConflictos.crear(estilo)
    // Con un país abierto, el resto se apaga y su contorno se marca.
    estilo.addLayerBelow(
        FillLayer("resto", "paises").apply { setProperties(fillColor(Tinta.MarProfundo.hex()), fillOpacity(0.62f), fillAntialias(false), visibility(Property.NONE)) }, "mares",
    )
    estilo.addLayerBelow(
        LineLayer("elegido", "paises").apply { setProperties(lineColor(Tinta.Papel.hex()), lineWidth(1.4f), lineJoin(Property.LINE_JOIN_ROUND), visibility(Property.NONE)) }, "mares",
    )
    for (menor in listOf(true, false)) {
        estilo.addLayerBelow(
            SymbolLayer(if (menor) "pasos-menores" else "pasos", "pasos").apply {
                if (menor) minZoom = 2.6f
                setFilter(eq(get("menor"), literal(menor)))
                setProperties(
                    iconImage(get("icono")), iconAllowOverlap(true), iconPadding(0f),
                    iconSize(interpolate(linear(), zoom(), stop(1, 0.7f), stop(4, 1.15f))),
                )
            },
            "rotulos-1",
        )
    }
    for (menor in listOf(true, false)) estilo.addLayer(
        SymbolLayer(if (menor) "citas-menores" else "citas", "citas").apply {
            // Los países pequeños esperan a que haya sitio, como sus rótulos.
            if (menor) minZoom = 2.8f
            setFilter(eq(get("menor"), literal(menor)))
            setProperties(
                // Si dos anillos chocan, se ve el de la cita más próxima.
                iconImage(get("icono")), symbolSortKey(get("orden")), iconPadding(1f),
                iconAnchor(Property.ICON_ANCHOR_BOTTOM), iconOffset(arrayOf(0f, -18f)),
                iconSize(interpolate(linear(), zoom(), stop(1, 0.8f), stop(4, 1.1f))),
            )
        },
    )
}

/** Raíz: Taiwán tiene 40 veces más barcos que Kerch y a escala lineal no se verían los dos. */
private fun grosor(habitual: Double) = (0.8 + 3.2 * sqrt(habitual / 240)).toFloat()

fun ponerCapas(estilo: Style, d: DatosCapas, dibujos: Dibujos) {
    if (!estilo.isFullyLoaded) return
    for (t in Trama.entries) (estilo.getLayer(idTrama(t)) as? FillLayer)?.setFilter(alguno("iso", d.sanciones.filter { it.trama == t }.map { it.iso }))

    val conDatos = d.pasos.filter { it.trafico != null }
    val grosores = match(get("paso"), literal(0.8f), *conDatos.map { stop(it.paso.id, literal(grosor(it.trafico!!.habitual))) }.toTypedArray())
    fun porZoom(f: Float) = Expression.product(grosores, literal(f))
    val caidos = conDatos.filter { it.trafico!!.cae }.map { it.paso.id }
    for ((id, filtro) in listOf("rutas" to Expression.not(alguno("paso", caidos)), "rutas-caida" to alguno("paso", caidos))) {
        (estilo.getLayer(id) as? LineLayer)?.apply {
            setFilter(all(filtro))
            setProperties(lineWidth(interpolate(linear(), zoom(), stop(1, porZoom(0.7f)), stop(5, porZoom(1.5f)))))
        }
    }
    estilo.getSourceAs<GeoJsonSource>("pasos")?.setGeoJson(
        coleccion(
            d.pasos.asSequence().map { p ->
                val cae = p.trafico?.cae == true
                val menor = !cae && (p.trafico?.habitual ?: 0.0) < 25
                rasgo(punto(p.paso.lat, p.paso.lon), """"paso":"${p.paso.id}","icono":"rombo-$cae","menor":$menor""")
            },
        ),
    )
    // Una cita por país: la primera. El resto se lee en la ficha.
    estilo.getSourceAs<GeoJsonSource>("citas")?.setGeoJson(
        coleccion(
            d.citas.asSequence().distinctBy { it.eleccion.iso }.mapIndexedNotNull { i, c ->
                val l = d.lugares[c.eleccion.iso] ?: return@mapIndexedNotNull null
                val icono = "cita-${c.eleccion.certeza}-${c.enAnillo()}"
                if (estilo.getImage(icono) == null) estilo.addImage(icono, dibujos.anillo(c))
                rasgo(punto(l.lat, l.lon), """"iso":"${c.eleccion.iso}","icono":"$icono","orden":$i,"menor":${l.rango > 2}""")
            },
        ),
    )
}

private fun punto(lat: Double, lon: Double) = """{"type":"Point","coordinates":[$lon,$lat]}"""

fun destacarPais(estilo: Style, iso: String?) {
    if (!estilo.isFullyLoaded) return
    val ver = visibility(if (iso == null) Property.NONE else Property.VISIBLE)
    (estilo.getLayer("resto") as? FillLayer)?.apply { iso?.let { setFilter(Expression.neq(get("iso"), literal(it))) }; setProperties(ver) }
    (estilo.getLayer("elegido") as? LineLayer)?.apply { iso?.let { setFilter(eq(get("iso"), literal(it))) }; setProperties(ver) }
}

fun mostrarCapas(estilo: Style, activas: Set<Capa>) {
    if (!estilo.isFullyLoaded) return
    for (capa in Capa.entries) {
        val ids = when (capa) {
            Capa.CONFLICTOS -> CapaConflictos.capas
            Capa.SANCIONES -> Trama.entries.map(::idTrama)
            Capa.ELECCIONES -> listOf("citas", "citas-menores")
            Capa.RUTAS -> RUTAS
        }
        ids.forEach { estilo.getLayer(it)?.setProperties(visibility(if (capa in activas) Property.VISIBLE else Property.NONE)) }
    }
}

/** De lo más pequeño a lo más grande: paso, anillo, conflicto y país. Las capas ocultas no responden. */
fun loTocado(mapa: MapLibreMap, x: Float, y: Float, margen: Float): Seleccion? {
    val zona = RectF(x - margen, y - margen, x + margen, y + margen)
    fun cerca(clave: String, vararg capas: String): String? = mapa.queryRenderedFeatures(zona, *capas).firstOrNull()?.getStringProperty(clave)
    cerca("paso", "pasos", "pasos-menores")?.let { return Seleccion(Capa.RUTAS, it) }
    cerca("iso", "citas", "citas-menores")?.let { return Seleccion(null, it) }
    CapaConflictos.familiaEn(mapa, x, y, margen)?.let { return Seleccion(Capa.CONFLICTOS, "$it") }
    return mapa.queryRenderedFeatures(android.graphics.PointF(x, y), "tierra").firstOrNull()
        ?.getStringProperty("iso")?.takeUnless { it.startsWith("x-") }?.let { Seleccion(null, it) }
}
