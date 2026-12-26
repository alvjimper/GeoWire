package es.radartensiones.busqueda

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import es.radartensiones.R
import es.radartensiones.ficha.Fila
import es.radartensiones.ficha.FilaPais
import es.radartensiones.ficha.Principal
import es.radartensiones.ficha.Secundario
import es.radartensiones.ficha.barcos
import es.radartensiones.ficha.porcentaje
import es.radartensiones.mapa.Capa
import es.radartensiones.mapa.Contenido
import es.radartensiones.mapa.Rombo
import es.radartensiones.mapa.Seleccion
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Tinta

/** Países que nadie busca por su nombre completo. */
private val ALIAS = mapOf(
    "USA" to listOf("EEUU", "USA"), "GBR" to listOf("Inglaterra", "UK", "Gran Bretaña"), "MMR" to listOf("Myanmar"), "NLD" to listOf("Holanda"),
    "PSE" to listOf("Gaza", "Cisjordania"), "COD" to listOf("República Democrática del Congo", "RDC"), "CAF" to listOf("República Centroafricana"),
    "ARE" to listOf("EAU"), "SWZ" to listOf("Suazilandia"), "BLR" to listOf("Belarús"), "CIV" to listOf("Ivory Coast"),
)

/** Sin texto es la lista completa de países por tensión: el equivalente del mapa para TalkBack. */
@Composable
fun Buscador(k: Contenido, alElegir: (Seleccion) -> Unit, alCerrar: () -> Unit) {
    val campo = rememberTextFieldState()
    val texto = campo.text.toString()
    val foco = remember { FocusRequester() }
    val teclado = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { foco.requestFocus() }
    val paises = remember(texto, k) { buscar(texto, k.porTension) { listOf(it.pais.nombre, it.pais.ingles) + ALIAS[it.pais.iso].orEmpty() } }
    val pasos = remember(texto, k) { if (plano(texto).isEmpty()) emptyList() else buscar(texto, k.capas.pasos) { listOf(it.paso.nombre) } }
    val etiqueta = stringResource(R.string.buscar)

    // El fondo recoge los toques para que no lleguen al mapa.
    Column(Modifier.fillMaxSize().background(Tinta.MarProfundo).clickable(interactionSource = null, indication = null) {}.safeDrawingPadding()) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).background(Tinta.Tierra, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 13.dp)) {
                BasicTextField(
                    campo, Modifier.fillMaxWidth().focusRequester(foco).semantics { contentDescription = etiqueta },
                    textStyle = Letra.lectura.copy(color = Tinta.Papel), lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(Tinta.Papel),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { teclado?.hide() },
                    decorator = { dentro -> Box { if (texto.isEmpty()) Secundario(etiqueta); dentro() } },
                )
            }
            Secundario(stringResource(R.string.cerrar), Modifier.clickable(role = Role.Button, onClick = alCerrar).padding(horizontal = 12.dp, vertical = 15.dp))
        }
        if (paises.isEmpty() && pasos.isEmpty()) {
            Principal(stringResource(R.string.sin_resultados, texto.trim()), Modifier.padding(20.dp))
        } else LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            if (texto.isBlank()) item { Secundario(stringResource(R.string.lista_completa), Modifier.padding(bottom = 8.dp)) }
            items(pasos, key = { it.paso.id }) { p ->
                Fila(
                    { Rombo(p.trafico?.cae == true, Modifier.size(26.dp)) }, p.paso.nombre,
                    p.trafico?.let { stringResource(R.string.barcos_dia, barcos(it.semana)) } ?: stringResource(R.string.sin_datos), p.trafico?.cambio?.let(::porcentaje),
                ) { alElegir(Seleccion(Capa.RUTAS, p.paso.id)) }
            }
            items(paises, key = { it.pais.iso }) { t -> FilaPais(t, k) { alElegir(Seleccion(null, t.pais.iso)) } }
        }
    }
}
