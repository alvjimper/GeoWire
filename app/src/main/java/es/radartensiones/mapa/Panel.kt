package es.radartensiones.mapa

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.radartensiones.R
import es.radartensiones.calculo.Familia
import es.radartensiones.calculo.Familias
import es.radartensiones.calculo.Sancionado
import es.radartensiones.calculo.Trama
import es.radartensiones.calculo.Ventana
import es.radartensiones.datos.Fuente
import es.radartensiones.ficha.ALTURA_FICHA
import es.radartensiones.ficha.ALTURA_RESUMEN
import es.radartensiones.ficha.CORTA
import es.radartensiones.ficha.FichaPais
import es.radartensiones.ficha.FichaPaso
import es.radartensiones.ficha.Fila
import es.radartensiones.ficha.FilaPais
import es.radartensiones.ficha.Hoja
import es.radartensiones.ficha.LARGA
import es.radartensiones.ficha.Principal
import es.radartensiones.ficha.Seccion
import es.radartensiones.ficha.Secundario
import es.radartensiones.ficha.aviso
import es.radartensiones.ficha.barcos
import es.radartensiones.ficha.UltimaHora
import es.radartensiones.ficha.cifra
import es.radartensiones.ficha.cuando
import es.radartensiones.ficha.frente
import es.radartensiones.ficha.muertes
import es.radartensiones.ficha.porcentaje
import es.radartensiones.ficha.subtitulo
import es.radartensiones.ficha.tipo
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Tinta

private val NOMBRES = mapOf(Capa.CONFLICTOS to R.string.capa_conflictos, Capa.SANCIONES to R.string.capa_sanciones, Capa.ELECCIONES to R.string.capa_elecciones, Capa.RUTAS to R.string.capa_rutas)

/** Lo de abajo: interruptores y cambios recientes, la lista de una capa o la ficha de lo tocado. */
@Composable
fun Panel(
    c: Conflictos,
    k: Contenido,
    activas: Set<Capa>,
    elegido: Seleccion?,
    abierta: Capa?,
    alto: Dp,
    alCambiar: (Capa) -> Unit,
    alAbrir: (Capa?) -> Unit,
    alElegir: (Seleccion?) -> Unit,
    alMetodo: () -> Unit,
    modifier: Modifier,
) {
    val familia = elegido?.takeIf { it.capa == Capa.CONFLICTOS }?.let { s -> c.datos.familias.firstOrNull { "${it.id}" == s.clave } }
    val paso = elegido?.takeIf { it.capa == Capa.RUTAS }?.let { s -> k.capas.pasos.firstOrNull { it.paso.id == s.clave } }
    val pais = elegido?.takeIf { it.capa == null }?.let { k.paises[it.clave] }
    when {
        abierta != null -> Hoja(abierta, ALTURA_FICHA, alto, modifier, {
            Cabecera({ Miniatura(abierta, Modifier.size(30.dp)) }, stringResource(NOMBRES.getValue(abierta)), "") { alAbrir(null) }
        }) {
            Column {
                when (abierta) {
                    Capa.CONFLICTOS -> ListaConflictos(c, alElegir)
                    Capa.SANCIONES -> ListaSanciones(k, alElegir)
                    Capa.ELECCIONES -> ListaElecciones(k, alElegir)
                    Capa.RUTAS -> ListaRutas(k, alElegir)
                }
            }
        }
        pais != null -> Hoja(elegido, ALTURA_FICHA, alto, modifier, { Cabecera(null, pais.nombre, subtitulo(pais, k)) { alElegir(null) } }) { FichaPais(pais, c, k, alElegir) }
        paso != null -> Hoja(elegido, ALTURA_FICHA, alto, modifier, {
            Cabecera({ Rombo(paso.trafico?.cae == true, Modifier.size(30.dp)) }, paso.paso.nombre, "") { alElegir(null) }
        }) { FichaPaso(paso, k, alElegir) }
        familia != null -> Hoja(elegido, ALTURA_FICHA, alto, modifier, {
            Cabecera({ Anillos(familia.tinta(), Modifier.size(30.dp)) }, familia.titulo(), "") { alElegir(null) }
        }) { FichaFamilia(familia, c.ventana, k, alElegir) }
        // Con letra grande o en horizontal, los interruptores necesitan más sitio.
        else -> Hoja("inicio", if (LocalDensity.current.fontScale > 1.4f || alto < 600.dp) ALTURA_FICHA else ALTURA_RESUMEN, alto, modifier, { Interruptores(activas, alCambiar, alAbrir) }) { Resumen(k, Capa.ELECCIONES in activas, alElegir, alMetodo) }
    }
}

@Composable
private fun Interruptores(activas: Set<Capa>, alCambiar: (Capa) -> Unit, alAbrir: (Capa) -> Unit) {
    // Con letra muy grande no caben dos por fila.
    val porFila = if (LocalDensity.current.fontScale > 1.4f) 1 else 2
    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Capa.entries.chunked(porFila).forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fila.forEach { Interruptor(it, it in activas, { alCambiar(it) }, { alAbrir(it) }, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Cabecera(muestra: (@Composable () -> Unit)?, titulo: String, detalle: String, alCerrar: () -> Unit) = Row(
    Modifier.padding(start = 20.dp, end = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    muestra?.invoke()
    Column(Modifier.weight(1f)) {
        Text(titulo, Modifier.semantics { heading() }, Tinta.Papel, style = Letra.titulo)
        if (detalle.isNotEmpty()) Secundario(detalle)
    }
    Secundario(stringResource(R.string.cerrar), Modifier.clickable(role = Role.Button, onClick = alCerrar).padding(horizontal = 12.dp, vertical = 15.dp))
}

@Composable
private fun Resumen(k: Contenido, elecciones: Boolean, alElegir: (Seleccion) -> Unit, alMetodo: () -> Unit) {
    UltimaHora(k)
    Seccion(stringResource(R.string.cambios)) {
        k.cambios.forEach { t ->
            val m = t.muertes!!
            Fila(null, t.pais.nombre, stringResource(R.string.en_90_dias, muertes(m.ahora)) + " " + m.frente(), m.variacion?.let(::porcentaje)) { alElegir(Seleccion(null, t.pais.iso)) }
        }
        Secundario(stringResource(R.string.cambios_nota, LARGA.format(k.hasta(Fuente.UCDP))) + k.aviso(Fuente.UCDP))
    }
    val proximas = k.capas.citas.filter { (it.dias ?: 999) <= 90 }
    if (elecciones && proximas.isNotEmpty()) Seccion(stringResource(R.string.proximas)) {
        proximas.forEach { c ->
            Fila({ AnilloCita(c.cierre, c.exacta, Modifier.size(26.dp)) }, k.nombre(c.eleccion.iso), c.tipo(), c.cuando()) { alElegir(Seleccion(null, c.eleccion.iso)) }
        }
    }
    Seccion(stringResource(R.string.mayor_tension)) {
        k.porTension.take(10).forEach { t -> FilaPais(t, k) { alElegir(Seleccion(null, t.pais.iso)) } }
        Secundario(stringResource(R.string.indice_nota))
        Text(
            stringResource(R.string.ver_metodo), Modifier.clickable(role = Role.Button, onClick = alMetodo).heightIn(min = 48.dp).padding(vertical = 14.dp),
            Tinta.Papel, style = Letra.etiqueta.copy(textDecoration = TextDecoration.Underline),
        )
    }
}

@Composable
private fun Interruptor(capa: Capa, activa: Boolean, alCambiar: () -> Unit, alAbrir: () -> Unit, modifier: Modifier) {
    val forma = RoundedCornerShape(12.dp)
    val nombre = stringResource(NOMBRES.getValue(capa))
    val ver = stringResource(R.string.ver_leyenda, nombre)
    val tinta = if (activa) Tinta.Papel else Tinta.Bruma
    Row(
        modifier.clip(forma).background(if (activa) Tinta.Tierra else Color.Transparent).border(1.dp, if (activa) Color.Transparent else Tinta.Tierra, forma),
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
            stringResource(R.string.ver),
            Modifier.clickable(role = Role.Button, onClick = alAbrir).semantics { contentDescription = ver }.padding(horizontal = 12.dp, vertical = 15.dp),
            Tinta.Bruma, style = Letra.etiqueta,
        )
    }
}

// Listas y leyendas

@Composable
private fun Clave(muestra: @Composable () -> Unit, texto: String) = Row(
    Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    muestra()
    Text(texto, color = Tinta.Papel, style = Letra.lectura)
}

/** Explicación, y debajo la fuente en segundo plano. */
@Composable
private fun Notas(vararg parrafos: String, fuente: String) = Column(
    Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    parrafos.forEach { Text(it, color = Tinta.Papel, style = Letra.lectura) }
    Text(fuente, color = Tinta.Bruma, style = Letra.etiqueta)
}

@Composable
private fun ListaConflictos(c: Conflictos, alElegir: (Seleccion) -> Unit) {
    Clave({ Anillos(Tinta.Papel, Modifier.size(26.dp)) }, stringResource(R.string.familias_clave))
    c.datos.familias.forEach { f ->
        Fila(
            { Anillos(f.tinta(), Modifier.size(26.dp)) }, f.titulo(),
            if (f.id == Familias.RESTO) stringResource(R.string.familia_resto_nota) else f.actores.take(3).joinToString(", "),
            pluralStringResource(R.plurals.muertes, f.muertes, cifra(f.muertes)),
        ) { alElegir(Seleccion(Capa.CONFLICTOS, "${f.id}")) }
    }
    Notas(
        stringResource(R.string.familias_regla), stringResource(R.string.isobaras_lectura), stringResource(R.string.isobaras_limites),
        fuente = stringResource(R.string.fuente_ucdp, c.version, LARGA.format(c.comprobado)),
    )
}

private val CLAVES = listOf(Trama.PAIS to R.string.trama_pais, Trama.PERSONAS to R.string.trama_personas, Trama.SIN_CONFIRMAR to R.string.trama_sin_confirmar)

@Composable
private fun ListaSanciones(k: Contenido, alElegir: (Seleccion) -> Unit) {
    val lista = k.capas.sanciones.sortedWith(compareBy({ it.trama }, { k.nombre(it.iso) }))
    for ((trama, texto) in CLAVES) {
        val suyos = lista.filter { it.trama == trama }
        if (suyos.isEmpty()) continue
        Clave({ MuestraTrama(trama, Modifier.size(26.dp)) }, stringResource(texto))
        suyos.forEach { s ->
            Fila(
                { MuestraTrama(trama, Modifier.size(26.dp)) }, k.nombre(s.iso), s.regimenes.joinToString(", ") { it.nombre },
                s.quien(),
            ) { alElegir(Seleccion(null, s.iso)) }
        }
    }
    Notas(
        stringResource(R.string.sanciones_regla), stringResource(R.string.sanciones_personas),
        fuente = stringResource(R.string.fuente_sanciones, LARGA.format(k.revisado)),
    )
}

private fun Sancionado.quien() = when {
    regimenes.any { "ONU" in it.quien } && regimenes.any { "UE" in it.quien } -> "ONU y UE"
    else -> regimenes.first().quien
}

@Composable
private fun ListaElecciones(k: Contenido, alElegir: (Seleccion) -> Unit) {
    Clave({ AnilloCita(0.7f, true, Modifier.size(26.dp)) }, stringResource(R.string.anillo_exacto))
    Clave({ AnilloCita(0.7f, false, Modifier.size(26.dp)) }, stringResource(R.string.anillo_dudoso))
    if (k.capas.citas.isEmpty()) Notas(fuente = stringResource(R.string.sin_elecciones))
    k.capas.citas.forEach { c ->
        Fila({ AnilloCita(c.cierre, c.exacta, Modifier.size(26.dp)) }, k.nombre(c.eleccion.iso), c.tipo(), c.cuando()) {
            alElegir(Seleccion(null, c.eleccion.iso))
        }
    }
    Notas(stringResource(R.string.elecciones_regla), fuente = stringResource(R.string.fuente_elecciones, LARGA.format(k.hasta(Fuente.ELECCIONES))) + k.aviso(Fuente.ELECCIONES))
}

@Composable
private fun ListaRutas(k: Contenido, alElegir: (Seleccion) -> Unit) {
    Clave({ MuestraRuta(false, Modifier.size(26.dp)) }, stringResource(R.string.ruta_normal))
    Clave({ MuestraRuta(true, Modifier.size(26.dp)) }, stringResource(R.string.ruta_caida))
    val lista = k.capas.pasos.sortedWith(compareBy({ it.trafico?.cae != true }, { -(it.trafico?.habitual ?: 0.0) }))
    lista.forEach { p ->
        Fila(
            { Rombo(p.trafico?.cae == true, Modifier.size(26.dp)) }, p.paso.nombre,
            p.trafico?.let { stringResource(R.string.barcos_dia, barcos(it.semana)) } ?: stringResource(R.string.sin_datos),
            p.trafico?.cambio?.let(::porcentaje),
        ) { alElegir(Seleccion(Capa.RUTAS, p.paso.id)) }
    }
    Notas(
        stringResource(R.string.rutas_regla), stringResource(R.string.rutas_limites),
        fuente = stringResource(R.string.fuente_rutas, LARGA.format(k.hasta(Fuente.PORTWATCH))) + k.aviso(Fuente.PORTWATCH),
    )
}

// Conflicto tocado en el mapa

@Composable
private fun FichaFamilia(f: Familia, v: Ventana, k: Contenido, alElegir: (Seleccion) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Principal(pluralStringResource(R.plurals.muertes, f.muertes, cifra(f.muertes)) + " " + stringResource(R.string.rango, cifra(f.baja), cifra(f.alta)))
        Principal(if (f.id == Familias.RESTO) stringResource(R.string.familia_resto_detalle) else f.actores.joinToString(", "))
        Secundario(stringResource(R.string.ficha_fuente, CORTA.format(v.desde), LARGA.format(v.hasta)))
    }
    val porPais = f.eventos.groupBy { it.paisGw }.mapValues { (_, e) -> e.sumOf(v::muertes) }
    val paises = k.tensiones.values.map { t -> t to t.pais.gw.sumOf { porPais[it] ?: 0.0 } }.filter { it.second >= 0.5 }.sortedByDescending { it.second }
    Seccion(stringResource(R.string.paises)) {
        paises.take(12).forEach { (t, n) -> Fila(null, t.pais.nombre, muertes(n), null) { alElegir(Seleccion(null, t.pais.iso)) } }
    }
}

@Composable
private fun Familia.titulo() = if (id == Familias.RESTO) stringResource(R.string.familia_resto) else nombre
private fun Familia.tinta() = Tinta.familia(color)
