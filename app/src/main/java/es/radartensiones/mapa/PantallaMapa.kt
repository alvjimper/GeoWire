package es.radartensiones.mapa

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import es.radartensiones.R
import es.radartensiones.calculo.Familia
import es.radartensiones.calculo.Familias
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Noche
import java.time.LocalDate

/** Separa el texto de las líneas del mapa que pasan por debajo. */
private val sombra = Shadow(Noche.MarProfundo, blurRadius = 14f)

@Composable
fun PantallaMapa(ajustes: Ajustes) {
    val contexto = LocalContext.current.applicationContext
    // La app puede quedarse abierta de un día para otro: los días que faltan se rehacen al volver.
    var hoy by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) { hoy = LocalDate.now(); onPauseOrDispose { } }
    val conflictos by produceState<Conflictos?>(null) { conflictos(contexto).collect { value = it } }
    val contenido by produceState<Contenido?>(null, hoy) { contenido(contexto, hoy).collect { value = it } }

    var activas by rememberSaveable { mutableStateOf(ajustes.capas) }
    var elegido by rememberSaveable { mutableStateOf<Seleccion?>(null) }
    var abierta by rememberSaveable { mutableStateOf<Capa?>(null) }
    var encuadre by remember { mutableStateOf<Encuadre?>(null) }
    val alto = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val margen = with(LocalDensity.current) { 280.dp.roundToPx() }

    BackHandler(abierta != null || elegido != null) { if (abierta != null) abierta = null else elegido = null }

    Box(Modifier.fillMaxSize().background(Noche.MarProfundo)) {
        Mapa(
            conflictos?.datos, contenido?.capas, activas, ajustes,
            elegido?.takeIf { it.capa == Capa.CONFLICTOS }?.clave?.toInt(), encuadre,
            alTocar = { elegido = it; abierta = null },
            modifier = Modifier.fillMaxSize(),
        )
        // El mapa se apaga hacia arriba para que el título y la barra de estado se lean siempre.
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(0f to Noche.MarProfundo.copy(alpha = 0.92f), 0.7f to Noche.MarProfundo.copy(alpha = 0.75f), 1f to Color.Transparent))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
        ) {
            Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, Noche.Papel, style = Letra.titulo.copy(shadow = sombra))
            conflictos?.let {
                Text(stringResource(R.string.datos_hasta, LARGA.format(it.ventana.hasta)), color = Noche.Papel, style = Letra.etiqueta.copy(shadow = sombra))
            }
        }
        val c = conflictos
        val k = contenido
        if (c != null && k != null) {
            Panel(
                c, k, activas, elegido, abierta, alto * 0.42f,
                alCambiar = { capa ->
                    activas = if (capa in activas) activas - capa else activas + capa
                    if (elegido?.capa == capa) elegido = null
                },
                alAbrir = { capa -> abierta = capa; elegido = null; if (capa != null) activas = activas + capa },
                alElegir = { s ->
                    elegido = s
                    abierta = null
                    s?.let { lugar(it, c, k) }?.let { (lat, lon) -> encuadre = Encuadre(lat, lon, margen) }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

private fun lugar(s: Seleccion, c: Conflictos, k: Contenido): Pair<Double, Double>? = when (s.capa) {
    Capa.CONFLICTOS -> c.datos.familias.firstOrNull { "${it.id}" == s.clave && it.id != Familias.RESTO }?.centro()
    Capa.RUTAS -> k.capas.pasos.first { it.paso.id == s.clave }.paso.run { lat to lon }
    else -> k.capas.lugares[s.clave]?.run { lat to lon }
}

/** Mediana de sus eventos: cae en el foco principal aunque haya alguno suelto muy lejos. */
private fun Familia.centro(): Pair<Double, Double>? {
    val e = eventos.filter { it.situable }
    if (e.isEmpty()) return null
    return e.map { it.lat }.sorted()[e.size / 2] to e.map { it.lon }.sorted()[e.size / 2]
}
