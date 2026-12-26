package es.radartensiones.mapa

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import es.radartensiones.R
import es.radartensiones.calculo.Familia
import es.radartensiones.calculo.Familias
import es.radartensiones.calculo.Ventana
import es.radartensiones.datos.Base
import es.radartensiones.datos.Fuente
import es.radartensiones.datos.Paises
import es.radartensiones.datos.fecha
import es.radartensiones.datos.leerDatos
import es.radartensiones.datos.sincronizador
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Noche
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private val ESPANOL = Locale.forLanguageTag("es-ES")
private val CORTA = DateTimeFormatter.ofPattern("d MMM", ESPANOL)
private val LARGA = DateTimeFormatter.ofPattern("d MMM yyyy", ESPANOL)

/** Separa el texto de las líneas del mapa que pasan por debajo. */
private val sombra = Shadow(Noche.MarProfundo, blurRadius = 14f)

private class Conflictos(val version: String, val comprobado: LocalDate, val ventana: Ventana, val datos: DatosConflictos)

/** Emite de nuevo cuando la descarga en segundo plano trae un archivo de UCDP nuevo. */
private fun conflictos(contexto: Context): Flow<Conflictos> = flow {
    sincronizador(contexto).sembrar { contexto.leerDatos("semilla.json") }
    val paises = Paises.leer(contexto.leerDatos("paises.json"))
    val datos = Base.de(contexto).datos()
    emitAll(
        datos.observar(Fuente.UCDP.name).filterNotNull().distinctUntilChangedBy { it.version }.map { e ->
            val ventana = Ventana.de90Dias(fecha(e.hasta))
            val eventos = datos.eventos().map { it.aUcdp() }
            // GEDEvent_v26_0_11.csv: el último archivo da la versión.
            val version = e.version.substringAfterLast("_v").removeSuffix(".csv").replace('_', '.')
            Conflictos(version, Instant.ofEpochMilli(e.exito).atZone(ZoneId.systemDefault()).toLocalDate(), ventana, prepararConflictos(eventos, ventana, paises.ucdp))
        },
    )
}.flowOn(Dispatchers.Default)

@Composable
fun PantallaMapa(ajustes: Ajustes) {
    val contexto = LocalContext.current.applicationContext
    val conflictos by produceState<Conflictos?>(null) { conflictos(contexto).collect { value = it } }
    var elegida by rememberSaveable { mutableStateOf<Int?>(null) }
    var abierto by rememberSaveable { mutableStateOf(false) }
    var encuadre by remember { mutableStateOf<Encuadre?>(null) }
    val alto = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val margen = with(LocalDensity.current) { 200.dp.roundToPx() }

    BackHandler(abierto || elegida != null) { if (abierto) abierto = false else elegida = null }

    Box(Modifier.fillMaxSize().background(Noche.MarProfundo)) {
        Mapa(
            conflictos?.datos, ajustes, elegida, encuadre,
            alTocar = { elegida = it; abierto = false },
            modifier = Modifier.fillMaxSize(),
        )
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, Noche.Papel, style = Letra.titulo.copy(shadow = sombra))
            conflictos?.let {
                Text(stringResource(R.string.datos_hasta, LARGA.format(it.ventana.hasta)), color = Noche.Papel, style = Letra.etiqueta.copy(shadow = sombra))
            }
        }
        conflictos?.let { c ->
            Panel(
                c, elegida, abierto, alto * 0.5f,
                alAbrir = { abierto = it },
                alElegir = { f ->
                    elegida = f?.id
                    abierto = false
                    f?.takeIf { it.id != Familias.RESTO }?.centro()?.let { (lat, lon) -> encuadre = Encuadre(lat, lon, margen) }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** Mediana de sus eventos: cae en el foco principal aunque haya alguno suelto muy lejos. */
private fun Familia.centro(): Pair<Double, Double>? {
    val e = eventos.filter { it.situable }
    if (e.isEmpty()) return null
    return e.map { it.lat }.sorted()[e.size / 2] to e.map { it.lon }.sorted()[e.size / 2]
}

@Composable
private fun Panel(
    c: Conflictos,
    elegida: Int?,
    abierto: Boolean,
    altoMaximo: Dp,
    alAbrir: (Boolean) -> Unit,
    alElegir: (Familia?) -> Unit,
    modifier: Modifier,
) {
    val familia = c.datos.familias.firstOrNull { it.id == elegida }
    Column(
        modifier
            .fillMaxWidth()
            .background(Noche.MarProfundo, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        if (familia != null && !abierto) {
            Ficha(familia, c.ventana, alVerTodos = { alElegir(null) })
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = stringResource(if (abierto) R.string.ocultar_detalle else R.string.ver_detalle),
                        role = Role.Button,
                    ) { alAbrir(!abierto) }
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                MuestraFamilias(c.datos.familias, Modifier.size(44.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.familias_titulo), color = Noche.Papel, style = Letra.lectura)
                    Text(stringResource(R.string.familias_resumen), color = Noche.Bruma, style = Letra.etiqueta)
                }
                Text(stringResource(if (abierto) R.string.cerrar else R.string.ver_lista), color = Noche.Papel, style = Letra.etiqueta)
            }
        }
        AnimatedVisibility(abierto) {
            LazyColumn(Modifier.heightIn(max = altoMaximo), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(c.datos.familias, key = { it.id }) { Fila(it) { alElegir(it) } }
                item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.familias_regla), color = Noche.Papel, style = Letra.lectura)
                        Text(stringResource(R.string.isobaras_lectura), color = Noche.Papel, style = Letra.lectura)
                        Text(stringResource(R.string.isobaras_limites), color = Noche.Papel, style = Letra.lectura)
                        Text(stringResource(R.string.fuente_ucdp, c.version, LARGA.format(c.comprobado)), color = Noche.Bruma, style = Letra.etiqueta)
                    }
                }
            }
        }
    }
}

@Composable
private fun Familia.titulo() = if (id == Familias.RESTO) stringResource(R.string.familia_resto) else nombre

private fun cifra(n: Int): String = NumberFormat.getIntegerInstance(ESPANOL).format(n)

@Composable
private fun Fila(f: Familia, alPulsar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = alPulsar).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Anillos(f.tinta(), Modifier.size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(f.titulo(), color = Noche.Papel, style = Letra.lectura)
            Text(
                if (f.id == Familias.RESTO) stringResource(R.string.familia_resto_nota) else f.actores.take(3).joinToString(", "),
                color = Noche.Bruma, style = Letra.etiqueta, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(pluralStringResource(R.plurals.muertes, f.muertes, cifra(f.muertes)), color = Noche.Papel, style = Letra.etiqueta)
    }
}

@Composable
private fun Ficha(f: Familia, v: Ventana, alVerTodos: () -> Unit) {
    Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Anillos(f.tinta(), Modifier.size(32.dp))
            Text(f.titulo(), Modifier.weight(1f).semantics { heading() }, Noche.Papel, style = Letra.titulo.copy(fontSize = 18.sp, lineHeight = 23.sp))
            Text(
                stringResource(R.string.ver_todos),
                Modifier.clickable(role = Role.Button, onClick = alVerTodos).padding(horizontal = 12.dp, vertical = 15.dp),
                Noche.Papel, style = Letra.etiqueta,
            )
        }
        Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                pluralStringResource(R.plurals.muertes, f.muertes, cifra(f.muertes)) + " " +
                    stringResource(R.string.rango, cifra(f.baja), cifra(f.alta)),
                color = Noche.Papel, style = Letra.lectura,
            )
            Text(
                if (f.id == Familias.RESTO) stringResource(R.string.familia_resto_detalle) else f.actores.joinToString(", "),
                color = Noche.Papel, style = Letra.lectura,
            )
            Text(
                stringResource(R.string.ficha_fuente, CORTA.format(v.desde), LARGA.format(v.hasta)),
                color = Noche.Bruma, style = Letra.etiqueta,
            )
        }
    }
}

private fun Familia.tinta() = Color(color.toColorInt())

@Composable
private fun Anillos(color: Color, modifier: Modifier) = Canvas(modifier) {
    for (i in 0..2) {
        drawCircle(color.copy(alpha = 0.6f + 0.2f * i), radius = size.minDimension / 2 * (1f - i * 0.33f), style = Stroke((1.1f + 0.4f * i).dp.toPx()))
    }
}

/** Miniatura de la capa: focos de colores distintos que se rozan sin mezclarse. */
@Composable
private fun MuestraFamilias(familias: List<Familia>, modifier: Modifier) {
    val tintas = familias.filter { it.id != Familias.RESTO }.take(3).map { it.tinta() }
    Canvas(modifier) {
        val lugares = listOf(Offset(0.32f, 0.36f), Offset(0.7f, 0.3f), Offset(0.56f, 0.72f))
        tintas.zip(lugares).forEach { (tinta, l) ->
            for (i in 0..2) {
                drawCircle(tinta.copy(alpha = 0.6f + 0.2f * i), size.minDimension * (0.28f - 0.09f * i), Offset(l.x * size.width, l.y * size.height), style = Stroke((1f + 0.35f * i).dp.toPx()))
            }
        }
    }
}
