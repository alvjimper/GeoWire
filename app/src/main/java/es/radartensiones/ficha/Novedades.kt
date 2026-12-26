package es.radartensiones.ficha

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import es.radartensiones.R
import es.radartensiones.calculo.Actualidad
import es.radartensiones.calculo.Suceso
import es.radartensiones.datos.Base
import es.radartensiones.datos.Noticia
import es.radartensiones.mapa.Contenido
import es.radartensiones.mapa.ESPANOL
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Tinta
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HORA = DateTimeFormatter.ofPattern("H:mm", ESPANOL)

/** null mientras se lee la base. */
@Composable
fun noticias(): List<Noticia>? {
    val contexto = LocalContext.current.applicationContext
    return produceState<List<Noticia>?>(null) { Base.de(contexto).datos().observarNoticias().collect { value = it } }.value
}

/** Hora fija y no "hace 5 minutos", que envejece en pantalla. */
@Composable
fun momento(ms: Long, hoy: LocalDate): String {
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val hora = HORA.format(t)
    return when (t.toLocalDate()) {
        hoy -> stringResource(R.string.hoy_a, hora)
        hoy.minusDays(1) -> stringResource(R.string.ayer_a, hora)
        else -> stringResource(R.string.dia_a, CORTA.format(t), hora)
    }
}

@Composable
private fun Noticia(titulo: String, detalle: String, url: String) {
    val abrir = LocalUriHandler.current
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = stringResource(R.string.abrir_original)) { try { abrir.openUri(url) } catch (_: IllegalArgumentException) { } }
            .heightIn(min = 56.dp).padding(vertical = 8.dp),
    ) {
        Principal(titulo)
        Secundario(detalle)
    }
}

@Composable
fun FilaSuceso(s: Suceso, hoy: LocalDate) {
    val otros = s.medios.drop(1)
    val medio = if (otros.isEmpty()) s.medios.first() else stringResource(R.string.medio_y, s.medios.first(), otros.joinToString(", "))
    Noticia(s.primera.titulo, "$medio · ${momento(s.primera.momento, hoy)}", s.primera.url)
}

@Composable
private fun FilaForo(n: Noticia, hoy: LocalDate) = Noticia(
    n.titulo, pluralStringResource(R.plurals.votos, n.votos, cifra(n.votos)) + " · " + pluralStringResource(R.plurals.comentarios, n.comentarios, cifra(n.comentarios)) + " · " + momento(n.momento, hoy), n.url,
)

@Composable
private fun VerMas(abierto: Boolean, alPulsar: () -> Unit) = Text(
    stringResource(if (abierto) R.string.ver_menos else R.string.ver_mas), Modifier.clickable(role = Role.Button, onClick = alPulsar).heightIn(min = 48.dp).padding(vertical = 14.dp),
    Tinta.Papel, style = Letra.etiqueta.copy(textDecoration = TextDecoration.Underline),
)

/** Panel inicial. */
@Composable
fun UltimaHora(k: Contenido) {
    val todas = noticias() ?: return
    val sucesos = remember(todas) { Actualidad.ultimaHora(todas) }
    var masSucesos by rememberSaveable { mutableStateOf(false) }
    Seccion(stringResource(R.string.ultima_hora)) {
        if (sucesos.isEmpty()) Principal(stringResource(R.string.ultima_hora_vacia))
        sucesos.take(if (masSucesos) 40 else 5).forEach { FilaSuceso(it, k.hoy) }
        if (sucesos.size > 5) VerMas(masSucesos) { masSucesos = !masSucesos }
        Secundario(stringResource(R.string.ultima_hora_nota))
    }
    val foro = remember(todas) { Actualidad.comunidad(todas) }
    var masForo by rememberSaveable { mutableStateOf(false) }
    if (foro.isNotEmpty()) Seccion(stringResource(R.string.comunidad)) {
        foro.take(if (masForo) 20 else 3).forEach { FilaForo(it, k.hoy) }
        if (foro.size > 3) VerMas(masForo) { masForo = !masForo }
        Secundario(stringResource(R.string.comunidad_nota))
    }
}

/** Ficha de un país: sale al momento, sin esperar a la búsqueda de GDELT. */
@Composable
fun NoticiasDe(iso: String, hoy: LocalDate) {
    val todas = noticias() ?: return
    val sucesos = remember(todas, iso) { Actualidad.de(iso, todas) }
    val foro = remember(todas, iso) { Actualidad.comunidad(todas, iso) }
    if (sucesos.isNotEmpty()) Seccion(stringResource(R.string.ultima_hora)) {
        sucesos.take(8).forEach { FilaSuceso(it, hoy) }
        Secundario(stringResource(R.string.ultima_hora_ficha))
    }
    if (foro.isNotEmpty()) Seccion(stringResource(R.string.comunidad)) {
        foro.take(3).forEach { FilaForo(it, hoy) }
        Secundario(stringResource(R.string.comunidad_nota))
    }
}
