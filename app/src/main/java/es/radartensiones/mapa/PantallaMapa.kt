package es.radartensiones.mapa

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.radartensiones.R
import es.radartensiones.calculo.Ventana
import es.radartensiones.datos.CopiaUcdp
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Noche
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ESPANOL = Locale.forLanguageTag("es-ES")
private val CORTA = DateTimeFormatter.ofPattern("d MMM", ESPANOL)
private val LARGA = DateTimeFormatter.ofPattern("d MMM yyyy", ESPANOL)

/** Separa el texto de las líneas del mapa que pasan por debajo. */
private val sombra = Shadow(Noche.MarProfundo, blurRadius = 14f)

private class Conflictos(val version: String, val descargado: LocalDate, val ventana: Ventana, val datos: DatosConflictos)

private suspend fun cargar(contexto: Context) = withContext(Dispatchers.Default) {
    val copia = CopiaUcdp.leer(contexto.assets.open("datos/ucdp.json").bufferedReader().use { it.readText() })
    val ventana = Ventana.de90Dias(copia.hasta)
    Conflictos(copia.version, copia.descargado, ventana, prepararConflictos(copia.eventos, ventana))
}

@Composable
fun PantallaMapa(ajustes: Ajustes) {
    val contexto = LocalContext.current.applicationContext
    val conflictos by produceState<Conflictos?>(null) { value = cargar(contexto) }

    Box(Modifier.fillMaxSize().background(Noche.MarProfundo)) {
        Mapa(conflictos?.datos, ajustes, Modifier.fillMaxSize())
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, Noche.Papel, style = Letra.titulo.copy(shadow = sombra))
            conflictos?.let {
                Text(stringResource(R.string.datos_hasta, LARGA.format(it.ventana.hasta)), color = Noche.Papel, style = Letra.etiqueta.copy(shadow = sombra))
            }
        }
        conflictos?.let { Leyenda(it, Modifier.align(Alignment.BottomCenter)) }
    }
}

@Composable
private fun Leyenda(c: Conflictos, modifier: Modifier) {
    var abierta by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxWidth()
            .background(Noche.MarProfundo, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .clickable(
                onClickLabel = stringResource(if (abierta) R.string.ocultar_detalle else R.string.ver_detalle),
                role = Role.Button,
            ) { abierta = !abierta }
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            MuestraIsobaras(Modifier.size(44.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.isobaras_titulo), color = Noche.Papel, style = Letra.lectura)
                Text(
                    stringResource(R.string.isobaras_fechas, CORTA.format(c.ventana.desde), LARGA.format(c.ventana.hasta)),
                    color = Noche.Bruma, style = Letra.etiqueta,
                )
            }
            Text(stringResource(if (abierta) R.string.cerrar else R.string.como_leerlo), color = Noche.Conflictos, style = Letra.etiqueta)
        }
        AnimatedVisibility(abierta) {
            Column(
                Modifier.padding(top = 16.dp).heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.isobaras_lectura), color = Noche.Papel, style = Letra.lectura)
                Text(stringResource(R.string.isobaras_limites), color = Noche.Papel, style = Letra.lectura)
                Text(
                    stringResource(R.string.fuente_ucdp, c.version, LARGA.format(c.descargado)),
                    color = Noche.Bruma, style = Letra.etiqueta,
                )
            }
        }
    }
}

@Composable
private fun MuestraIsobaras(modifier: Modifier) = Canvas(modifier) {
    for (i in 0..3) {
        val f = 1f - i * 0.25f
        val t = Size(size.width * f, size.height * f * 0.8f)
        drawOval(
            Noche.Conflictos.copy(alpha = 0.5f + 0.16f * i),
            topLeft = Offset((size.width - t.width) * 0.55f, (size.height - t.height) * 0.45f),
            size = t,
            style = Stroke((0.9f + 0.3f * i).dp.toPx()),
        )
    }
}
