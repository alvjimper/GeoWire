package es.radartensiones.mapa

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import es.radartensiones.R
import es.radartensiones.tema.DIA
import es.radartensiones.tema.NOCHE
import es.radartensiones.tema.Tinta
import es.radartensiones.tema.hex
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.MapLibre
import org.maplibre.android.WellKnownTileServer
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

private val INICIO = CameraPosition.Builder().target(LatLng(24.0, 32.0)).zoom(1.75).build()

/** Lo que debe quedar en el centro de la pantalla. */
data class Encuadre(val lat: Double, val lon: Double, val zoom: Double)

/**
 * Extras de adb para probar: --ez medir true, --es camara lat,lon,zoom, --es capas sanciones,rutas, --es ficha SDN|chokepoint6.
 */
class Ajustes(val medir: Boolean, val camara: CameraPosition, val capas: Set<Capa>, val ficha: Seleccion?) {
    companion object {
        fun de(i: Intent) = Ajustes(
            i.getBooleanExtra("medir", false),
            i.getStringExtra("camara")?.split(",")?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 3 }
                ?.let { (lat, lon, z) -> CameraPosition.Builder().target(LatLng(lat, lon)).zoom(z).build() } ?: INICIO,
            i.getStringExtra("capas")?.uppercase()?.split(",")?.mapNotNull { n -> Capa.entries.firstOrNull { it.name == n } }?.toSet()
                ?: setOf(Capa.CONFLICTOS, Capa.RUTAS),
            i.getStringExtra("ficha")?.let { Seleccion(if (it.startsWith("chokepoint")) Capa.RUTAS else null, it) },
        )
    }
}

@Composable
fun Mapa(
    datos: DatosConflictos?,
    capas: DatosCapas?,
    activas: Set<Capa>,
    ajustes: Ajustes,
    elegida: Int?,
    pais: String?,
    encuadre: Encuadre?,
    alTocar: (Seleccion?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val contexto = LocalContext.current
    val vista = remember { crearVista(contexto, ajustes) }
    val dibujos = remember { Dibujos(contexto) }
    var mapa by remember { mutableStateOf<MapLibreMap?>(null) }
    var estilo by remember { mutableStateOf<Style?>(null) }
    var listo by remember { mutableStateOf(false) }
    var yaRevelado by rememberSaveable { mutableStateOf(false) }

    val ciclo = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(ciclo, vista) {
        val observador = LifecycleEventObserver { _, evento ->
            when (evento) {
                Lifecycle.Event.ON_START -> vista.onStart()
                Lifecycle.Event.ON_RESUME -> vista.onResume()
                Lifecycle.Event.ON_PAUSE -> vista.onPause()
                Lifecycle.Event.ON_STOP -> vista.onStop()
                else -> Unit
            }
        }
        ciclo.addObserver(observador)
        onDispose {
            ciclo.removeObserver(observador)
            if (ciclo.currentState.isAtLeast(Lifecycle.State.RESUMED)) vista.onPause()
            if (ciclo.currentState.isAtLeast(Lifecycle.State.STARTED)) vista.onStop()
            vista.onDestroy()
        }
    }

    LaunchedEffect(vista) {
        val m = suspendCancellableCoroutine { c -> vista.getMapAsync { c.resume(it) } }
        m.setMinZoomPreference(1.0)
        m.setMaxZoomPreference(8.0)
        m.setLatLngBoundsForCameraTarget(LatLngBounds.from(85.0, 180.0, -75.0, -180.0))
        mapa = m
        estilo = suspendCancellableCoroutine { c ->
            m.setStyle(Style.Builder().fromJson(estiloJson(contexto))) { c.resume(it) }
        }.also { crearCapas(it, dibujos) }
    }

    LaunchedEffect(estilo, datos) {
        val e = estilo ?: return@LaunchedEffect
        val d = datos ?: return@LaunchedEffect
        val animar = !yaRevelado && ValueAnimator.areAnimatorsEnabled()
        CapaConflictos.poner(e, d)
        yaRevelado = true
        if (animar) CapaConflictos.revelar(e) else CapaConflictos.destacar(e, elegida)
        listo = true
        if (ajustes.medir) mapa?.let { medirFps(it) }
    }

    LaunchedEffect(estilo, capas) { ponerCapas(estilo ?: return@LaunchedEffect, capas ?: return@LaunchedEffect, dibujos) }
    LaunchedEffect(estilo, activas) { mostrarCapas(estilo ?: return@LaunchedEffect, activas) }
    LaunchedEffect(estilo, listo, elegida) { if (listo) estilo?.let { CapaConflictos.destacar(it, elegida) } }

    LaunchedEffect(estilo, pais) { destacarPais(estilo ?: return@LaunchedEffect, pais) }

    LaunchedEffect(mapa, encuadre) {
        val m = mapa ?: return@LaunchedEffect
        val e = encuadre ?: return@LaunchedEffect
        val camara = CameraPosition.Builder().target(LatLng(e.lat, e.lon)).zoom(e.zoom).build()
        m.animateCamera(CameraUpdateFactory.newCameraPosition(camara), if (ValueAnimator.areAnimatorsEnabled()) 600 else 1)
    }

    val margenTacto = with(LocalDensity.current) { 22.dp.toPx() }
    val tocar by rememberUpdatedState(alTocar)
    DisposableEffect(mapa) {
        val oyente = MapLibreMap.OnMapClickListener { punto ->
            mapa?.let { m ->
                val p = m.projection.toScreenLocation(punto)
                tocar(loTocado(m, p.x, p.y, margenTacto))
            }
            true
        }
        mapa?.addOnMapClickListener(oyente)
        onDispose { mapa?.removeOnMapClickListener(oyente) }
    }

    // TalkBack no puede leer un mapa: se le remite a la lista equivalente.
    val voz = stringResource(R.string.mapa_voz)
    AndroidView(factory = { vista.apply { contentDescription = voz } }, modifier = modifier)
}

/** El estilo lleva los colores de noche; de día se cambian aquí para no mantener dos archivos iguales. */
private fun estiloJson(contexto: Context): String {
    val noche = contexto.assets.open("mapa/estilo.json").use { it.readBytes().decodeToString() }
    if (!Tinta.dia) return noche
    val cambios = with(NOCHE) { listOf(marProfundo, tierra, costa, papel, bruma) }.zip(with(DIA) { listOf(marProfundo, tierra, costa, papel, bruma) })
        .map { (a, b) -> a.hex() to b.hex() } + listOf("#86A9B8" to "#2F6480", "#C9D7D8" to "#33505C") // mares y países pequeños
    return cambios.fold(noche) { t, (a, b) -> t.replace(a, b) }
}

private fun crearVista(contexto: Context, ajustes: Ajustes): MapView {
    MapLibre.getInstance(contexto, null, WellKnownTileServer.MapLibre)
    val opciones = MapLibreMapOptions.createFromAttributes(contexto)
        .camera(ajustes.camara)
        .logoEnabled(false)
        .attributionEnabled(false) // las fuentes se citan en la propia interfaz
        .compassEnabled(false)
        .rotateGesturesEnabled(false)
        .tiltGesturesEnabled(false)
        .foregroundLoadColor(Tinta.MarProfundo.toArgb())
    return MapView(contexto, opciones).apply {
        onCreate(null)
        setMaximumFps(120)
    }
}

/** Recorrido fijo de cámara para medir. Escribe los fps en el registro con la etiqueta RADAR_FPS. */
private suspend fun medirFps(mapa: MapLibreMap) {
    val muestras = ArrayList<Double>()
    mapa.setOnFpsChangedListener { muestras += it }
    val ruta = listOf(LatLng(15.0, 100.0) to 2.5, LatLng(48.0, 35.0) to 4.5, LatLng(10.0, 10.0) to 3.0, LatLng(5.0, -74.0) to 4.5, LatLng(24.0, 32.0) to 1.75)
    for ((destino, zoom) in ruta) {
        suspendCancellableCoroutine { c ->
            mapa.animateCamera(
                CameraUpdateFactory.newLatLngZoom(destino, zoom), 2500,
                object : MapLibreMap.CancelableCallback {
                    override fun onCancel() = c.resume(Unit)
                    override fun onFinish() = c.resume(Unit)
                },
            )
        }
    }
    mapa.setOnFpsChangedListener(null)
    val o = muestras.sorted()
    if (o.isNotEmpty()) {
        Log.i("RADAR_FPS", "muestras=${o.size} media=%.1f mediana=%.1f p5=%.1f".format(o.average(), o[o.size / 2], o[o.size / 20]))
    }
}
