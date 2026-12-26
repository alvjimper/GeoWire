package es.radartensiones.mapa

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import es.radartensiones.R
import es.radartensiones.calculo.Cita
import es.radartensiones.calculo.Familia
import es.radartensiones.calculo.Familias
import es.radartensiones.calculo.Regimen
import es.radartensiones.calculo.Sancionado
import es.radartensiones.calculo.Trafico
import es.radartensiones.calculo.Trama
import es.radartensiones.calculo.Ventana
import es.radartensiones.datos.Fuente
import es.radartensiones.datos.Situacion
import es.radartensiones.datos.fecha
import es.radartensiones.datos.situacion
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Noche
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

private val CORTA = DateTimeFormatter.ofPattern("d MMM", ESPANOL)
val LARGA: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", ESPANOL)
private val MES = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", ESPANOL)
private val NOMBRES = mapOf(Capa.CONFLICTOS to R.string.capa_conflictos, Capa.SANCIONES to R.string.capa_sanciones, Capa.ELECCIONES to R.string.capa_elecciones, Capa.RUTAS to R.string.capa_rutas)

@Composable
fun Panel(
    c: Conflictos,
    k: Contenido,
    activas: Set<Capa>,
    elegido: Seleccion?,
    abierta: Capa?,
    altoMaximo: Dp,
    alCambiar: (Capa) -> Unit,
    alAbrir: (Capa?) -> Unit,
    alElegir: (Seleccion?) -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Noche.MarProfundo, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        if (elegido != null && abierta == null) Ficha(c, k, elegido, altoMaximo) { alElegir(null) }
        // Con letra muy grande no caben dos por fila.
        val porFila = if (LocalDensity.current.fontScale > 1.4f) 1 else 2
        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Capa.entries.chunked(porFila).forEach { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fila.forEach { Interruptor(it, it in activas, it == abierta, { alCambiar(it) }, { alAbrir(if (it == abierta) null else it) }, Modifier.weight(1f)) }
                }
            }
        }
        AnimatedVisibility(abierta != null) {
            LazyColumn(Modifier.heightIn(max = altoMaximo), contentPadding = PaddingValues(bottom = 16.dp)) {
                when (abierta) {
                    Capa.CONFLICTOS -> conflictos(c, alElegir)
                    Capa.SANCIONES -> sanciones(k, alElegir)
                    Capa.ELECCIONES -> elecciones(k, alElegir)
                    Capa.RUTAS -> rutas(k, alElegir)
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun Interruptor(capa: Capa, activa: Boolean, abierta: Boolean, alCambiar: () -> Unit, alAbrir: () -> Unit, modifier: Modifier) {
    val forma = RoundedCornerShape(12.dp)
    val nombre = stringResource(NOMBRES.getValue(capa))
    val ver = stringResource(R.string.ver_leyenda, nombre)
    val tinta = if (activa) Noche.Papel else Noche.Bruma
    Row(
        modifier.clip(forma).background(if (activa) Noche.Tierra else Color.Transparent).border(1.dp, if (activa) Color.Transparent else Noche.Tierra, forma),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .combinedClickable(onLongClickLabel = ver, onLongClick = alAbrir, onClick = alCambiar)
                .semantics { role = Role.Switch; toggleableState = ToggleableState(activa) }
                .heightIn(min = 48.dp).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Miniatura(capa, Modifier.size(24.dp).alpha(if (activa) 1f else 0.45f))
            Text(nombre, color = tinta, style = Letra.etiqueta, maxLines = 1)
        }
        Text(
            stringResource(if (abierta) R.string.cerrar else R.string.ver),
            Modifier.clickable(role = Role.Button, onClick = alAbrir).semantics { if (!abierta) contentDescription = ver }.padding(horizontal = 12.dp, vertical = 15.dp),
            Noche.Bruma, style = Letra.etiqueta,
        )
    }
}

// Listas y leyendas

@Composable
private fun Fila(muestra: @Composable () -> Unit, titulo: String, detalle: String, cifra: String?, alPulsar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = alPulsar).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        muestra()
        Column(Modifier.weight(1f)) {
            Text(titulo, color = Noche.Papel, style = Letra.lectura)
            Text(detalle, color = Noche.Bruma, style = Letra.etiqueta, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        cifra?.let { Text(it, color = Noche.Papel, style = Letra.etiqueta) }
    }
}

@Composable
private fun Clave(muestra: @Composable () -> Unit, texto: String) = Row(
    Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    muestra()
    Text(texto, color = Noche.Papel, style = Letra.lectura)
}

/** Explicación, y debajo la fuente en segundo plano. */
@Composable
private fun Notas(vararg parrafos: String, fuente: String) = Column(
    Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    parrafos.forEach { Text(it, color = Noche.Papel, style = Letra.lectura) }
    Text(fuente, color = Noche.Bruma, style = Letra.etiqueta)
}

/** Si la fuente falla o va con retraso, se dice junto a sus datos. */
@Composable
private fun Contenido.aviso(f: Fuente): String = when (estados[f.name]?.situacion(hoy)) {
    Situacion.CAIDA -> " " + stringResource(R.string.fuente_caida)
    Situacion.ATRASADA -> " " + stringResource(R.string.fuente_atrasada)
    else -> ""
}

private fun Contenido.hasta(f: Fuente) = estados[f.name]?.let { LARGA.format(fecha(it.hasta)) } ?: "—"

private fun LazyListScope.conflictos(c: Conflictos, alElegir: (Seleccion) -> Unit) {
    item { Clave({ Anillos(Noche.Papel, Modifier.size(26.dp)) }, stringResource(R.string.familias_clave)) }
    items(c.datos.familias, key = { it.id }) { f ->
        Fila(
            { Anillos(f.tinta(), Modifier.size(26.dp)) }, f.titulo(),
            if (f.id == Familias.RESTO) stringResource(R.string.familia_resto_nota) else f.actores.take(3).joinToString(", "),
            pluralStringResource(R.plurals.muertes, f.muertes, cifra(f.muertes)),
        ) { alElegir(Seleccion(Capa.CONFLICTOS, "${f.id}")) }
    }
    item {
        Notas(
            stringResource(R.string.familias_regla), stringResource(R.string.isobaras_lectura), stringResource(R.string.isobaras_limites),
            fuente = stringResource(R.string.fuente_ucdp, c.version, LARGA.format(c.comprobado)),
        )
    }
}

private val CLAVES = listOf(Trama.PAIS to R.string.trama_pais, Trama.PERSONAS to R.string.trama_personas, Trama.SIN_CONFIRMAR to R.string.trama_sin_confirmar)

private fun LazyListScope.sanciones(k: Contenido, alElegir: (Seleccion) -> Unit) {
    val lista = k.capas.sanciones.sortedWith(compareBy({ it.trama }, { k.nombres[it.iso] }))
    for ((trama, texto) in CLAVES) {
        val suyos = lista.filter { it.trama == trama }
        if (suyos.isEmpty()) continue
        item { Clave({ MuestraTrama(trama, Modifier.size(26.dp)) }, stringResource(texto)) }
        items(suyos, key = { it.iso }) { s ->
            Fila(
                { MuestraTrama(trama, Modifier.size(26.dp)) }, k.nombres[s.iso] ?: s.iso, s.regimenes.joinToString(", ") { it.nombre },
                s.quien(),
            ) { alElegir(Seleccion(Capa.SANCIONES, s.iso)) }
        }
    }
    item {
        Notas(
            stringResource(R.string.sanciones_regla), stringResource(R.string.sanciones_personas),
            fuente = stringResource(R.string.fuente_sanciones, LARGA.format(k.revisado)),
        )
    }
}

private fun Sancionado.quien() = when {
    regimenes.any { "ONU" in it.quien } && regimenes.any { "UE" in it.quien } -> "ONU y UE"
    else -> regimenes.first().quien
}

private fun LazyListScope.elecciones(k: Contenido, alElegir: (Seleccion) -> Unit) {
    item { Clave({ AnilloCita(0.7f, true, Modifier.size(26.dp)) }, stringResource(R.string.anillo_exacto)) }
    item { Clave({ AnilloCita(0.7f, false, Modifier.size(26.dp)) }, stringResource(R.string.anillo_dudoso)) }
    if (k.capas.citas.isEmpty()) item { Notas(fuente = stringResource(R.string.sin_elecciones)) }
    items(k.capas.citas, key = { it.eleccion.id }) { c ->
        Fila({ AnilloCita(c.cierre, c.exacta, Modifier.size(26.dp)) }, k.nombres[c.eleccion.iso] ?: c.eleccion.iso, c.tipo(), c.cuando()) {
            alElegir(Seleccion(Capa.ELECCIONES, c.eleccion.iso))
        }
    }
    item {
        Notas(stringResource(R.string.elecciones_regla), fuente = stringResource(R.string.fuente_elecciones, k.hasta(Fuente.ELECCIONES)) + k.aviso(Fuente.ELECCIONES))
    }
}

private fun LazyListScope.rutas(k: Contenido, alElegir: (Seleccion) -> Unit) {
    item { Clave({ MuestraRuta(false, Modifier.size(26.dp)) }, stringResource(R.string.ruta_normal)) }
    item { Clave({ MuestraRuta(true, Modifier.size(26.dp)) }, stringResource(R.string.ruta_caida)) }
    val lista = k.capas.pasos.sortedWith(compareBy({ it.trafico?.cae != true }, { -(it.trafico?.habitual ?: 0.0) }))
    items(lista, key = { it.paso.id }) { p ->
        Fila(
            { Rombo(p.trafico?.cae == true, Modifier.size(26.dp)) }, p.paso.nombre,
            p.trafico?.let { stringResource(R.string.barcos_dia, barcos(it.semana)) } ?: stringResource(R.string.sin_datos),
            p.trafico?.cambio?.let(::porcentaje),
        ) { alElegir(Seleccion(Capa.RUTAS, p.paso.id)) }
    }
    item {
        Notas(
            stringResource(R.string.rutas_regla), stringResource(R.string.rutas_limites),
            fuente = stringResource(R.string.fuente_rutas, k.hasta(Fuente.PORTWATCH)) + k.aviso(Fuente.PORTWATCH),
        )
    }
}

// Fichas breves de lo que se toca en el mapa

@Composable
private fun Ficha(c: Conflictos, k: Contenido, s: Seleccion, altoMaximo: Dp, alCerrar: () -> Unit) {
    when (s.capa) {
        Capa.CONFLICTOS -> c.datos.familias.firstOrNull { "${it.id}" == s.clave }?.let { f ->
            Marco({ Anillos(f.tinta(), Modifier.size(30.dp)) }, f.titulo(), altoMaximo, alCerrar) { FichaFamilia(f, c.ventana) }
        }
        Capa.SANCIONES -> k.capas.sanciones.firstOrNull { it.iso == s.clave }?.let { x ->
            Marco({ MuestraTrama(x.trama, Modifier.size(30.dp)) }, k.nombres[x.iso] ?: x.iso, altoMaximo, alCerrar) { x.regimenes.forEach { FichaRegimen(it, k.hoy) } }
        }
        Capa.ELECCIONES -> k.capas.citas.filter { it.eleccion.iso == s.clave }.takeIf { it.isNotEmpty() }?.let { l ->
            Marco({ AnilloCita(l[0].cierre, l[0].exacta, Modifier.size(30.dp)) }, k.nombres[s.clave] ?: s.clave, altoMaximo, alCerrar) {
                l.forEach { FichaCita(it) }
                Secundario(stringResource(R.string.fuente_elecciones, k.hasta(Fuente.ELECCIONES)) + k.aviso(Fuente.ELECCIONES))
            }
        }
        Capa.RUTAS -> k.capas.pasos.firstOrNull { it.paso.id == s.clave }?.let { p ->
            Marco({ Rombo(p.trafico?.cae == true, Modifier.size(30.dp)) }, p.paso.nombre, altoMaximo, alCerrar) {
                p.trafico?.let { FichaPaso(it) } ?: Principal(stringResource(R.string.sin_datos))
                Secundario(stringResource(R.string.fuente_rutas, k.hasta(Fuente.PORTWATCH)) + k.aviso(Fuente.PORTWATCH))
            }
        }
    }
}

@Composable
private fun Marco(muestra: @Composable () -> Unit, titulo: String, altoMaximo: Dp, alCerrar: () -> Unit, cuerpo: @Composable () -> Unit) =
    Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            muestra()
            Text(titulo, Modifier.weight(1f).semantics { heading() }, Noche.Papel, style = Letra.titulo.copy(fontSize = 18.sp, lineHeight = 23.sp))
            Text(
                stringResource(R.string.cerrar),
                Modifier.clickable(role = Role.Button, onClick = alCerrar).padding(horizontal = 12.dp, vertical = 15.dp), Noche.Bruma, style = Letra.etiqueta,
            )
        }
        Column(Modifier.heightIn(max = altoMaximo).verticalScroll(rememberScrollState()).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { cuerpo() }
    }

@Composable private fun Principal(t: String) = Text(t, color = Noche.Papel, style = Letra.lectura)
@Composable private fun Secundario(t: String) = Text(t, color = Noche.Bruma, style = Letra.etiqueta)

@Composable
private fun FichaFamilia(f: Familia, v: Ventana) {
    Principal(pluralStringResource(R.plurals.muertes, f.muertes, cifra(f.muertes)) + " " + stringResource(R.string.rango, cifra(f.baja), cifra(f.alta)))
    Principal(if (f.id == Familias.RESTO) stringResource(R.string.familia_resto_detalle) else f.actores.joinToString(", "))
    Secundario(stringResource(R.string.ficha_fuente, CORTA.format(v.desde), LARGA.format(v.hasta)))
}

@Composable
private fun FichaRegimen(r: Regimen, hoy: LocalDate) = Column(Modifier.padding(bottom = 8.dp)) {
    Principal(r.nombre)
    if (r.nota.isNotEmpty()) Secundario(r.nota)
    val alcance = stringResource(if (r.contraPais) R.string.contra_pais else R.string.contra_personas)
    val plazo = when {
        !r.vigente(hoy) -> stringResource(R.string.sin_confirmar_desde, LARGA.format(LocalDate.parse(r.caduca)))
        r.caduca == null -> stringResource(R.string.vigente, LARGA.format(LocalDate.parse(r.revisado)))
        else -> stringResource(R.string.vigente_hasta, LARGA.format(LocalDate.parse(r.caduca)))
    }
    Secundario("${r.quien}. $alcance $plazo")
}

@Composable
private fun FichaCita(c: Cita) {
    val dias = c.dias
    Principal("${c.tipo()}: ${c.cuando()}")
    when (c.eleccion.certeza) {
        "dia" -> Secundario(if (dias == 0) stringResource(R.string.es_hoy) else pluralStringResource(R.plurals.faltan, dias ?: 0, dias ?: 0))
        "dudosa" -> Secundario(stringResource(R.string.fecha_dudosa, c.eleccion.otrasFechas.split(",").joinToString(", ") { LARGA.format(LocalDate.parse(it)) }))
        else -> Secundario(stringResource(R.string.fecha_sin_fijar))
    }
}

@Composable
private fun FichaPaso(t: Trafico) {
    Principal(stringResource(R.string.paso_semana, barcos(t.semana), barcos(t.semanaAntes)) + (t.cambio?.let { " (${porcentaje(it)})." } ?: "."))
    Principal(stringResource(R.string.paso_mes, barcos(t.mes), barcos(t.habitual)))
}

@Composable
private fun Cita.tipo() = stringResource(
    when (eleccion.tipo) {
        "presidenciales" -> R.string.presidenciales
        "legislativas" -> R.string.legislativas
        "referéndum" -> R.string.referendum
        else -> R.string.generales
    },
)

private fun Cita.cuando() = when (eleccion.certeza) {
    "dia", "dudosa" -> LARGA.format(fecha)
    "mes" -> MES.format(fecha)
    else -> "${fecha.year}"
}

@Composable
private fun Familia.titulo() = if (id == Familias.RESTO) stringResource(R.string.familia_resto) else nombre
private fun Familia.tinta() = Color(color.toColorInt())
private fun cifra(n: Int): String = NumberFormat.getIntegerInstance(ESPANOL).format(n)
private fun barcos(x: Double): String = if (x < 9.95) "%.1f".format(ESPANOL, x) else cifra(x.roundToInt())
private fun porcentaje(x: Double): String = x.roundToInt().let { (if (it < 0) "−" else if (it > 0) "+" else "") + "${abs(it)}\u00A0%" }
