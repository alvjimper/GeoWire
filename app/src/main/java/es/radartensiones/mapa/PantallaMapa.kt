package es.radartensiones.mapa

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import es.radartensiones.R
import es.radartensiones.calculo.Familia
import es.radartensiones.calculo.Familias
import es.radartensiones.calculo.bajo
import es.radartensiones.calculo.encajar
import es.radartensiones.busqueda.Buscador
import es.radartensiones.ficha.ALTURA_FICHA
import es.radartensiones.datos.Situacion
import es.radartensiones.datos.actualizarNoticias
import es.radartensiones.datos.conexion
import es.radartensiones.datos.situacion
import es.radartensiones.ficha.LARGA
import es.radartensiones.metodo.Metodo
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Tinta
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Separa el texto de las líneas del mapa que pasan por debajo. */
private val sombra get() = Shadow(Tinta.MarProfundo, blurRadius = 14f)

@Composable
fun PantallaMapa(ajustes: Ajustes) {
    val contexto = LocalContext.current.applicationContext
    // La app puede quedarse abierta de un día para otro: los días que faltan se rehacen al volver.
    var hoy by remember { mutableStateOf(LocalDate.now()) }
    val ambito = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        hoy = LocalDate.now()
        ambito.launch(Dispatchers.IO) { actualizarNoticias(contexto, CUARTO_DE_HORA) }
        onPauseOrDispose { }
    }
    val conflictos by produceState<Conflictos?>(null) { conflictos(contexto).collect { value = it } }
    val contenido by produceState<Contenido?>(null, hoy) { contenido(contexto, hoy).collect { value = it } }

    var activas by rememberSaveable { mutableStateOf(ajustes.capas) }
    var elegido by rememberSaveable { mutableStateOf(ajustes.ficha) }
    var abierta by rememberSaveable { mutableStateOf<Capa?>(null) }
    var encuadre by remember { mutableStateOf<Encuadre?>(null) }
    val alto = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val ancho = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val vibracion = LocalHapticFeedback.current
    var buscando by rememberSaveable { mutableStateOf(false) }
    var metodo by rememberSaveable { mutableStateOf(false) }
    val hayRed by remember { conexion(contexto) }.collectAsState(true)

    fun encuadrar(s: Seleccion) {
        val c = conflictos ?: return
        val k = contenido ?: return
        val (lat, lon, zoom) = lugar(s, c, k, ancho.value, alto.value * (1 - ALTURA_FICHA) - CABECERA) ?: return
        // El hueco libre está entre la cabecera y la ficha. Los márgenes de MapLibre no sirven: cerca del polo no los respeta.
        encuadre = Encuadre(bajo(lat, zoom, (alto.value * ALTURA_FICHA - CABECERA) / 2), lon, zoom)
    }

    LaunchedEffect(conflictos == null || contenido == null) { ajustes.ficha?.let(::encuadrar) } // solo en pruebas

    BackHandler(abierta != null || elegido != null || buscando || metodo) { if (metodo) metodo = false else if (buscando) buscando = false else if (abierta != null) abierta = null else elegido = null }

    Box(Modifier.fillMaxSize().background(Tinta.MarProfundo)) {
        Mapa(
            conflictos?.datos, contenido?.capas, activas, ajustes,
            elegido?.takeIf { it.capa == Capa.CONFLICTOS }?.clave?.toInt(), elegido?.takeIf { it.capa == null }?.clave, encuadre,
            alTocar = { s ->
                elegido = s
                abierta = null
                // Un país se encuadra; un conflicto o un paso ya están donde se ha tocado.
                if (s != null && s.capa == null) { vibracion.performHapticFeedback(HapticFeedbackType.ContextClick); encuadrar(s) }
            },
            modifier = Modifier.fillMaxSize(),
        )
        // El mapa se apaga hacia arriba para que el título y la barra de estado se lean siempre.
        Row(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(0f to Tinta.MarProfundo.copy(alpha = 0.92f), 0.7f to Tinta.MarProfundo.copy(alpha = 0.75f), 1f to Color.Transparent))
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 20.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, Tinta.Papel, style = Letra.titulo.copy(shadow = sombra))
                // La fecha lleva al estado de cada fuente: cualquier cifra tiene su origen a un toque.
                val ver = stringResource(R.string.ver_metodo)
                Column(Modifier.clickable(contenido != null, ver, Role.Button) { metodo = true }.heightIn(min = 48.dp).padding(end = 12.dp, bottom = 8.dp)) {
                    val lineas = conflictos?.let { listOfNotNull(stringResource(R.string.datos_hasta, LARGA.format(it.ventana.hasta)), contenido?.novedad(hayRed)) }
                    for (t in lineas ?: listOf(stringResource(R.string.preparando))) Text(t, color = Tinta.Papel, style = Letra.etiqueta.copy(shadow = sombra))
                    if (lineas != null) Text(stringResource(R.string.metodo), color = Tinta.Papel, style = Letra.etiqueta.copy(shadow = sombra, textDecoration = TextDecoration.Underline))
                }
            }
            val buscar = stringResource(R.string.buscar)
            Lupa(Modifier.clickable(role = Role.Button) { buscando = true }.semantics { contentDescription = buscar }.size(48.dp).padding(13.dp))
        }
        val c = conflictos
        val k = contenido
        if (c != null && k != null) {
            Panel(
                c, k, activas, elegido, abierta, alto,
                alCambiar = { capa ->
                    activas = if (capa in activas) activas - capa else activas + capa
                    if (elegido?.capa == capa) elegido = null
                },
                alAbrir = { capa -> abierta = capa; elegido = null; if (capa != null) activas = activas + capa },
                alElegir = { s ->
                    elegido = s
                    abierta = null
                    s?.let(::encuadrar)
                },
                alMetodo = { metodo = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            if (buscando) Buscador(k, alElegir = { s -> buscando = false; abierta = null; elegido = s; encuadrar(s) }, alCerrar = { buscando = false })
            if (metodo) Metodo(k) { metodo = false }
        }
    }
}

/** Lo que conviene saber antes de fiarse de los datos: sin red, copia inicial o fuentes con problemas. */
@Composable
private fun Contenido.novedad(hayRed: Boolean): String? {
    val contexto = LocalContext.current
    val instalada = remember { contexto.packageManager.getPackageInfo(contexto.packageName, 0).firstInstallTime }
    val copia = estados.values.all { it.exito < instalada }
    val malas = estados.values.count { it.situacion(hoy) != Situacion.OK }
    return when {
        !hayRed -> stringResource(if (copia) R.string.sin_conexion_copia else R.string.sin_conexion)
        copia -> stringResource(R.string.copia_inicial, LARGA.format(Instant.ofEpochMilli(estados.values.maxOf { it.exito }).atZone(ZoneId.systemDefault())))
        malas == 1 -> stringResource(R.string.problema_una)
        malas > 1 -> stringResource(R.string.problema_varias, malas)
        else -> null
    }
}

private const val CUARTO_DE_HORA = 15 * 60_000L

/** Alto de la cabecera, en dp. */
private const val CABECERA = 110f

/** Latitud, longitud y zoom. Un país cabe entero en el hueco de [ancho] por [alto] dp que deja la ficha. */
private fun lugar(s: Seleccion, c: Conflictos, k: Contenido, ancho: Float, alto: Float): Triple<Double, Double, Double>? = when (s.capa) {
    Capa.CONFLICTOS -> c.datos.familias.firstOrNull { "${it.id}" == s.clave && it.id != Familias.RESTO }?.centro()?.let { (lat, lon) -> Triple(lat, lon, 3.4) }
    Capa.RUTAS -> k.capas.pasos.first { it.paso.id == s.clave }.paso.run { Triple(lat, lon, 4.0) }
    else -> k.capas.lugares[s.clave]?.let { encajar(it.marco, ancho, alto, CABECERA) }
}

/** Mediana de sus eventos: cae en el foco principal aunque haya alguno suelto muy lejos. */
private fun Familia.centro(): Pair<Double, Double>? {
    val e = eventos.filter { it.situable }
    if (e.isEmpty()) return null
    return e.map { it.lat }.sorted()[e.size / 2] to e.map { it.lon }.sorted()[e.size / 2]
}
