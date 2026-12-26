package es.radartensiones.ficha

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.radartensiones.R
import es.radartensiones.calculo.Cita
import es.radartensiones.calculo.Muertes
import es.radartensiones.calculo.Tension
import es.radartensiones.datos.Fuente
import es.radartensiones.datos.Situacion
import es.radartensiones.datos.situacion
import es.radartensiones.mapa.Contenido
import es.radartensiones.mapa.ESPANOL
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Noche
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

val CORTA: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", ESPANOL)
val LARGA: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", ESPANOL)
val MES: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", ESPANOL)

fun cifra(n: Int): String = NumberFormat.getIntegerInstance(ESPANOL).format(n)
fun barcos(x: Double): String = if (x < 9.95) "%.1f".format(ESPANOL, x) else cifra(x.roundToInt())
fun porcentaje(x: Double): String = x.roundToInt().let { (if (it < 0) "−" else if (it > 0) "+" else "") + "${cifra(abs(it))}\u00A0%" }

/** 1,62 billones, 49,1 millones. En español un billón es un millón de millones. */
fun magnitud(x: Double): String {
    val (valor, unidad) = when {
        x >= 1e12 -> x / 1e12 to " billones"
        x >= 1e6 -> x / 1e6 to " millones"
        else -> return cifra(x.roundToInt())
    }
    val f = NumberFormat.getNumberInstance(ESPANOL).apply { maximumFractionDigits = if (valor < 10) 2 else if (valor < 100) 1 else 0 }
    return f.format(valor) + unidad
}

@Composable fun Principal(t: String, modifier: Modifier = Modifier) = Text(t, modifier, Noche.Papel, style = Letra.lectura)
@Composable fun Secundario(t: String, modifier: Modifier = Modifier) = Text(t, modifier, Noche.Bruma, style = Letra.etiqueta)

@Composable
fun Seccion(titulo: String, cuerpo: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(titulo, Modifier.semantics { heading() }, Noche.Papel, style = Letra.titulo.copy(fontSize = 16.sp, lineHeight = 21.sp))
    cuerpo()
}

@Composable
fun Fila(muestra: (@Composable () -> Unit)?, titulo: String, detalle: String, cifra: String?, alPulsar: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = alPulsar).heightIn(min = 56.dp).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    muestra?.invoke()
    Column(Modifier.weight(1f)) {
        Principal(titulo)
        Text(detalle, color = Noche.Bruma, style = Letra.etiqueta, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    cifra?.let { Text(it, color = Noche.Papel, style = Letra.etiqueta) }
}

@Composable
fun FilaPais(t: Tension, k: Contenido, alPulsar: () -> Unit) =
    Fila(null, t.pais.nombre, t.indice?.let { i -> i.tramo.replaceFirstChar { it.uppercase() } + if (i.parcial) " · " + stringResource(R.string.parcial) else "" } ?: stringResource(R.string.sin_datos), t.indice?.let { "${it.total}" }, alPulsar)

/** Dato con su nombre a la izquierda. */
@Composable
fun Dato(nombre: String, valor: String, nota: String = "") = Row(
    Modifier.fillMaxWidth().padding(vertical = 3.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Secundario(nombre, Modifier.weight(0.38f).padding(top = 2.dp))
    Column(Modifier.weight(0.62f)) {
        Principal(valor)
        if (nota.isNotEmpty()) Secundario(nota)
    }
}

/** Abre la página original en el navegador. */
@Composable
fun Enlace(texto: String, url: String) {
    val abrir = LocalUriHandler.current
    Text(
        texto,
        Modifier.clickable(role = Role.Button) { try { abrir.openUri(url) } catch (_: IllegalArgumentException) { } }.heightIn(min = 48.dp).padding(vertical = 14.dp),
        Noche.Papel, style = Letra.etiqueta.copy(textDecoration = TextDecoration.Underline),
    )
}

/** Si la fuente falla o va con retraso, se dice junto a sus datos. */
@Composable
fun Contenido.aviso(f: Fuente): String = when (estados[f.name]?.situacion(hoy)) {
    Situacion.CAIDA -> " " + stringResource(R.string.fuente_caida)
    Situacion.ATRASADA -> " " + stringResource(R.string.fuente_atrasada)
    else -> ""
}

@Composable
fun muertes(x: Double): String = x.roundToInt().let { pluralStringResource(R.plurals.muertes, it, cifra(it)) }

/** Comparación con los 90 días anteriores, sin porcentajes cuando antes no hubo ninguna. */
@Composable
fun Muertes.frente(): String = when {
    antes.roundToInt() == 0 && ahora.roundToInt() == 0 -> stringResource(R.string.antes_tampoco)
    antes.roundToInt() == 0 -> stringResource(R.string.antes_ninguna)
    else -> stringResource(R.string.antes_muertes, cifra(antes.roundToInt()), porcentaje(variacion ?: 0.0))
}

@Composable
fun Cita.tipo() = stringResource(
    when (eleccion.tipo) {
        "presidenciales" -> R.string.presidenciales
        "legislativas" -> R.string.legislativas
        "referéndum" -> R.string.referendum
        else -> R.string.generales
    },
)

fun Cita.cuando(): String = when (eleccion.certeza) {
    "dia", "dudosa" -> LARGA.format(fecha)
    "mes" -> MES.format(fecha)
    else -> "${fecha.year}"
}
