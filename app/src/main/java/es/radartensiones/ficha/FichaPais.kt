package es.radartensiones.ficha

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.radartensiones.R
import es.radartensiones.calculo.Cita
import es.radartensiones.calculo.Componente
import es.radartensiones.calculo.ConfigIndice
import es.radartensiones.calculo.Familias
import es.radartensiones.calculo.Muertes
import es.radartensiones.calculo.Regimen
import es.radartensiones.calculo.Tension
import es.radartensiones.calculo.Ventana
import es.radartensiones.datos.Base
import es.radartensiones.datos.Fuente
import es.radartensiones.datos.Pais
import es.radartensiones.datos.Resumen
import es.radartensiones.datos.Titular
import es.radartensiones.datos.fecha
import es.radartensiones.datos.sincronizador
import es.radartensiones.mapa.Anillos
import es.radartensiones.mapa.Capa
import es.radartensiones.mapa.Conflictos
import es.radartensiones.mapa.Contenido
import es.radartensiones.mapa.ESPANOL
import es.radartensiones.mapa.Rombo
import es.radartensiones.mapa.Seleccion
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Tinta
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val MES_CORTO = DateTimeFormatter.ofPattern("MMM yyyy", ESPANOL)
private val REGIONES = mapOf(
    "Africa" to R.string.africa, "Asia" to R.string.asia, "Europe" to R.string.europa, "Americas" to R.string.america, "Middle East" to R.string.oriente,
)
private val IDIOMAS = mapOf(
    "english" to "inglés", "spanish" to "español", "french" to "francés", "portuguese" to "portugués", "german" to "alemán", "italian" to "italiano",
    "arabic" to "árabe", "russian" to "ruso", "chinese" to "chino", "turkish" to "turco",
)

private enum class Carga { BUSCANDO, LISTA, FALLO }

/** Wikidata da Jerusalén como capital de Israel; la ONU no la reconoce (resolución 478) y tampoco ha declarado otra. */
const val SIN_CAPITAL = "ISR"

/** Quita del resumen de Wikipedia la frase que da una capital que la ONU no reconoce. */
fun sinCapital(texto: String) = texto.split(Regex("(?<=[.!?])\\s+(?=\\p{Lu})")).filterNot { it.contains("capital", true) }.joinToString(" ")

/** Capital y región, bajo el nombre. */
@Composable
fun subtitulo(p: Pais, k: Contenido): String = listOfNotNull(
    if (p.iso == SIN_CAPITAL) stringResource(R.string.embajadas_tel_aviv) else k.textos[p.iso]?.capital?.takeIf { it.isNotEmpty() }, REGIONES[p.region]?.let { stringResource(it) },
).joinToString(" · ")

@Composable
fun FichaPais(p: Pais, c: Conflictos, k: Contenido, alElegir: (Seleccion) -> Unit) {
    val contexto = LocalContext.current.applicationContext
    val datos = remember { Base.de(contexto).datos() }
    val resumen by produceState<Resumen?>(null, p.iso) { datos.observarResumen(p.iso).collect { value = it } }
    val titulares by produceState(emptyList<Titular>(), p.iso) { datos.observarTitulares(p.iso).collect { value = it } }
    val carga by produceState(Carga.BUSCANDO, p.iso) {
        value = if (withContext(Dispatchers.IO) { sincronizador(contexto).abrirFicha(p.iso) }) Carga.LISTA else Carga.FALLO
    }
    val t = k.tensiones.getValue(p.iso)
    val citas = k.capas.citas.filter { it.eleccion.iso == p.iso }

    IndiceConDesglose(t, c.ventana, k)
    DISPUTAS[p.iso]?.let { Secundario(stringResource(it)) }
    Perfil(p, k)
    Seccion(stringResource(R.string.en_pocas_palabras)) {
        t.muertes?.let { Principal(violencia(it, c.ventana)) }
        k.capas.sanciones.firstOrNull { it.iso == p.iso }?.let { s ->
            val vigentes = s.regimenes.filter { it.vigente(k.hoy) }
            when {
                vigentes.any { it.contraPais } -> Principal(stringResource(R.string.frase_contra_pais, quienes(vigentes.filter { it.contraPais })))
                vigentes.isNotEmpty() -> Principal(stringResource(R.string.frase_contra_personas, quienes(vigentes)))
            }
        }
        citas.firstOrNull()?.let { Principal(stringResource(R.string.frase_eleccion, it.tipo().lowercase(), it.cuando())) }
        resumen?.let {
            val omite = p.iso == SIN_CAPITAL && sinCapital(it.texto) != it.texto
            Principal(if (omite) sinCapital(it.texto) else it.texto, Modifier.padding(top = 6.dp))
            if (omite) Secundario(stringResource(R.string.resumen_sin_capital))
            if (it.url.isNotEmpty()) Enlace(stringResource(R.string.wikipedia), it.url)
        }
    }
    ConflictosDe(p, t, c, k, alElegir)
    Sanciones(p, k)
    if (citas.isNotEmpty()) Seccion(stringResource(R.string.capa_elecciones)) { citas.forEach { FichaCita(it) } }
    val pasos = k.capas.pasos.filter { p.iso in it.paso.paises }
    if (pasos.isNotEmpty()) Seccion(stringResource(R.string.mar)) {
        pasos.forEach { x ->
            Fila(
                { Rombo(x.trafico?.cae == true, Modifier.size(26.dp)) }, x.paso.nombre,
                x.trafico?.let { stringResource(R.string.barcos_dia, barcos(it.semana)) } ?: stringResource(R.string.sin_datos), x.trafico?.cambio?.let(::porcentaje),
            ) { alElegir(Seleccion(Capa.RUTAS, x.paso.id)) }
        }
        Secundario(stringResource(R.string.mar_nota))
    }
    DatosBasicos(p, k)
    NoticiasDe(p.iso, k.hoy)
    Seccion(stringResource(R.string.titulares)) {
        Secundario(stringResource(R.string.titulares_aviso))
        titulares.forEach { x ->
            Enlace(x.titulo, x.url)
            Secundario("${x.medio} · ${IDIOMAS[x.idioma] ?: x.idioma} · ${LARGA.format(fecha(x.dia))}")
        }
        when {
            carga == Carga.BUSCANDO && titulares.isEmpty() -> Principal(stringResource(R.string.titulares_buscando))
            carga == Carga.FALLO -> Principal(stringResource(if (titulares.isEmpty()) R.string.titulares_fallo else R.string.titulares_viejos) + " " + stringResource(R.string.titulares_reintento))
            titulares.isEmpty() -> Principal(stringResource(R.string.titulares_ninguno))
        }
    }
    Vacios(p, t, citas, k)
    FuentesDe(c, k)
}

private fun quienes(r: List<Regimen>) = listOf("UE", "ONU").filter { q -> r.any { q in it.quien } }.joinToString(" y ") { "la $it" }

@Composable
private fun violencia(m: Muertes, v: Ventana): String {
    val desde = CORTA.format(v.desde)
    val hasta = LARGA.format(v.hasta)
    if (m.ahora.roundToInt() == 0) return stringResource(R.string.sin_violencia, desde, hasta) + " " + m.frente()
    return stringResource(R.string.frase_muertes, muertes(m.ahora), desde, hasta) + " " + m.frente()
}

@Composable
private fun IndiceConDesglose(t: Tension, v: Ventana, k: Contenido) {
    var abierto by rememberSaveable(t.pais.iso) { mutableStateOf(false) }
    val i = t.indice
    if (i == null) {
        Principal(stringResource(R.string.sin_indice))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.ver_desglose), role = Role.Button) { abierto = !abierto }.semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("${i.total}", color = Tinta.Papel, style = Letra.titulo.copy(fontSize = 44.sp, lineHeight = 50.sp, fontFeatureSettings = "tnum"))
            Column(Modifier.weight(1f)) {
                Text(i.tramo.replaceFirstChar { it.uppercase() }, color = Tinta.Papel, style = Letra.titulo.copy(fontSize = 17.sp))
                Secundario(stringResource(if (i.parcial) R.string.indice_parcial else R.string.indice))
            }
            Secundario(stringResource(if (abierto) R.string.ocultar else R.string.desglose), Modifier.padding(vertical = 15.dp))
        }
        if (abierto) {
            for (c in Componente.entries) Parte(c, i.puntos[c], i.maximo(c), detalle(c, t, v, k))
            Secundario(stringResource(R.string.indice_nota))
        }
    }
}

@Composable
private fun Parte(c: Componente, puntos: Int?, maximo: Int, detalle: String) = Column(
    Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    Row {
        Principal(
            stringResource(
                when (c) {
                    Componente.VIOLENCIA -> R.string.violencia
                    Componente.CAMBIO -> R.string.cambio
                    Componente.PRENSA -> R.string.prensa
                    Componente.SANCIONES -> R.string.capa_sanciones
                },
            ),
            Modifier.weight(1f),
        )
        Text(if (puntos == null) stringResource(R.string.sin_datos) else stringResource(R.string.puntos, puntos, maximo), color = Tinta.Papel, style = Letra.etiqueta)
    }
    if (puntos != null) Box(Modifier.fillMaxWidth().height(4.dp).background(Tinta.Tierra, RoundedCornerShape(2.dp))) {
        if (puntos > 0) Box(Modifier.fillMaxWidth(puntos / maximo.toFloat()).height(4.dp).background(Tinta.Papel, RoundedCornerShape(2.dp)))
    }
    Secundario(detalle)
}

@Composable
private fun detalle(c: Componente, t: Tension, v: Ventana, k: Contenido): String = when (c) {
    Componente.VIOLENCIA -> stringResource(R.string.detalle_violencia, muertes(t.muertes!!.ahora), CORTA.format(v.desde), LARGA.format(v.hasta))
    Componente.CAMBIO -> if (t.muertes!!.ahora < ConfigIndice.CAMBIO_MINIMO) stringResource(R.string.detalle_cambio_minimo, ConfigIndice.CAMBIO_MINIMO.toInt()) else t.muertes.frente()
    Componente.PRENSA -> t.prensa?.let {
        fun p(x: Double) = "%.1f\u00A0%%".format(ESPANOL, x * 100)
        stringResource(R.string.detalle_prensa, p(it.semana), p(it.habitual), LARGA.format(k.hasta(Fuente.GDELT)))
    } ?: stringResource(R.string.detalle_prensa_poca)
    Componente.SANCIONES -> stringResource(
        when {
            t.regimen -> R.string.detalle_sanciones_si
            k.capas.sanciones.any { it.iso == t.pais.iso } -> R.string.detalle_sanciones_personas
            else -> R.string.detalle_sanciones_no
        },
        LARGA.format(k.revisado),
    )
}

/** Doce meses de UCDP. Un mes sin fila es un mes sin muertes, pero solo si UCDP cubre el país. */
@Composable
private fun Perfil(p: Pais, k: Contenido) {
    if (p.gw.isEmpty()) return
    val fin = YearMonth.from(k.hasta(Fuente.UCDP))
    val meses = remember(p, k) {
        val filas = p.gw.flatMap { k.meses[it].orEmpty() }.groupBy { it.mes }
        (11L downTo 0).map { fin.minusMonths(it) }.map { m -> m to filas[m.year * 100 + m.monthValue].orEmpty() }
    }
    if (meses.all { (_, f) -> f.sumOf { it.mejor } == 0 }) return
    val valores = remember(meses) { meses.map { (_, f) -> f.sumOf { it.mejor }.toDouble() } }
    Seccion(stringResource(R.string.perfil)) {
        val mayor = valores.indices.maxBy { valores[it] }
        Barograma(
            valores, Tinta.Conflictos, MES_CORTO.format(meses.first().first), MES_CORTO.format(meses.last().first),
            stringResource(R.string.perfil_voz, muertes(valores.last()), MES.format(fin), muertes(valores[mayor]), MES.format(meses[mayor].first)),
            { i ->
                val f = meses[i].second
                val rango = if (f.isEmpty()) "" else " " + stringResource(R.string.rango, cifra(f.sumOf { it.baja }), cifra(f.sumOf { it.alta }))
                "${MES.format(meses[i].first)}: ${muertes(valores[i])}$rango"
            },
        )
        Secundario(stringResource(R.string.perfil_nota))
    }
}

@Composable
private fun ConflictosDe(p: Pais, t: Tension, c: Conflictos, k: Contenido, alElegir: (Seleccion) -> Unit) {
    val m = t.muertes ?: return
    if (m.ahora.roundToInt() == 0) return
    val suyos = remember(p, c) {
        c.datos.familias.mapNotNull { f -> f.eventos.filter { it.paisGw in p.gw }.takeIf { it.isNotEmpty() }?.let { f to it } }
            .map { (f, e) -> Triple(f, e, e.sumOf(c.ventana::muertes)) }.sortedByDescending { it.third }
    }
    val sinLugar = remember(suyos) { suyos.sumOf { (_, e, _) -> e.filter { !it.situable }.sumOf(c.ventana::muertes) } }
    Seccion(stringResource(R.string.capa_conflictos)) {
        Principal(muertes(m.ahora) + " " + stringResource(R.string.rango, cifra(m.baja.roundToInt()), cifra(m.alta.roundToInt())))
        for ((f, e, n) in suyos) {
            val actores = remember(e) { Familias.actores(e, k.ucdp).joinToString(", ") }
            Fila(
                { Anillos(Tinta.familia(f.color), Modifier.size(26.dp)) }, if (f.id == Familias.RESTO) stringResource(R.string.familia_resto) else f.nombre,
                actores.ifEmpty { stringResource(R.string.sin_identificar) }, muertes(n),
            ) { alElegir(Seleccion(Capa.CONFLICTOS, "${f.id}")) }
        }
        if (sinLugar > m.ahora / 4) Secundario(stringResource(R.string.sin_lugar, cifra(sinLugar.roundToInt())))
        Secundario(stringResource(R.string.ficha_fuente, CORTA.format(c.ventana.desde), LARGA.format(c.ventana.hasta)))
    }
}

/** Dos cosas distintas que nunca se mezclan: regímenes sobre el país y nombres vinculados a él. */
@Composable
private fun Sanciones(p: Pais, k: Contenido) {
    k.capas.sanciones.firstOrNull { it.iso == p.iso }?.let { s ->
        Seccion(stringResource(R.string.regimenes)) { s.regimenes.forEach { FichaRegimen(it, k.hoy) } }
    }
    k.vinculados[p.iso]?.let { v ->
        Seccion(stringResource(R.string.vinculados)) {
            Principal(
                listOfNotNull(
                    v.personas.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.personas, it, cifra(it)) },
                    v.entidades.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.entidades, it, cifra(it)) },
                    v.otros.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.otros, it, cifra(it)) },
                ).joinToString(", "),
            )
            Secundario(stringResource(R.string.vinculados_nota, LARGA.format(k.hasta(Fuente.OPENSANCTIONS))) + k.aviso(Fuente.OPENSANCTIONS))
        }
    }
}

@Composable
fun FichaRegimen(r: Regimen, hoy: LocalDate) = Column(Modifier.padding(bottom = 4.dp)) {
    Principal(r.nombre)
    if (r.nota.isNotEmpty()) Secundario(r.nota)
    val alcance = stringResource(if (r.contraPais) R.string.contra_pais else R.string.contra_personas)
    val plazo = when {
        !r.vigente(hoy) -> stringResource(R.string.sin_confirmar_desde, LARGA.format(LocalDate.parse(r.caduca)))
        r.caduca == null -> stringResource(R.string.vigente, LARGA.format(LocalDate.parse(r.revisado)))
        else -> stringResource(R.string.vigente_hasta, LARGA.format(LocalDate.parse(r.caduca)))
    }
    Secundario("${r.quien}. $alcance $plazo")
    if (r.medidas.isNotEmpty()) Secundario(stringResource(R.string.medidas, r.medidas.joinToString(", ")))
    Enlace(stringResource(R.string.ver_regimen), r.url)
}

@Composable
fun FichaCita(c: Cita) {
    val dias = c.dias
    Principal("${c.tipo()}: ${c.cuando()}")
    when (c.eleccion.certeza) {
        "dia" -> Secundario(if (dias == 0) stringResource(R.string.es_hoy) else pluralStringResource(R.plurals.faltan, dias ?: 0, dias ?: 0))
        "dudosa" -> Secundario(stringResource(R.string.fecha_dudosa, c.eleccion.otrasFechas.split(",").joinToString(", ") { LARGA.format(LocalDate.parse(it)) }))
        else -> Secundario(stringResource(R.string.fecha_sin_fijar))
    }
}

@Composable
private fun DatosBasicos(p: Pais, k: Contenido) {
    val i = k.indicadores[p.iso].orEmpty().associateBy { it.clave }
    val t = k.textos[p.iso]
    if (i.isEmpty() && t == null) return
    Seccion(stringResource(R.string.basicos)) {
        if (p.iso == SIN_CAPITAL) Dato(stringResource(R.string.capital), stringResource(R.string.capital_israel), stringResource(R.string.capital_israel_nota))
        else t?.capital?.takeIf { it.isNotEmpty() }?.let { Dato(stringResource(R.string.capital), it) }
        t?.gobierno?.takeIf { it.isNotEmpty() }?.let { Dato(stringResource(R.string.gobierno), it) }
        i["poblacion"]?.let { Dato(stringResource(R.string.poblacion), magnitud(it.valor), "${it.anio}") }
        i["pib"]?.let { Dato(stringResource(R.string.pib), magnitud(it.valor) + (if (it.valor >= 1e6) " de" else "") + " dólares", "${it.anio}") }
        i["inflacion"]?.let { Dato(stringResource(R.string.inflacion), "%.1f\u00A0%%".format(ESPANOL, it.valor), "${it.anio}") }
        Secundario(stringResource(R.string.basicos_fuente) + k.aviso(Fuente.BASICOS))
    }
}

/** Lo que no hay se resume junto, en vez de dejar secciones vacías. */
@Composable
private fun Vacios(p: Pais, t: Tension, citas: List<Cita>, k: Contenido) {
    val frases = listOfNotNull(
        R.string.sin_sanciones.takeIf { k.capas.sanciones.none { it.iso == p.iso } },
        R.string.sin_vinculados.takeIf { p.iso !in k.vinculados },
        R.string.sin_elecciones.takeIf { citas.isEmpty() },
        R.string.sin_indicadores.takeIf { k.indicadores[p.iso].isNullOrEmpty() },
        R.string.sin_prensa.takeIf { t.prensa == null },
    )
    if (frases.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { frases.forEach { Secundario(stringResource(it)) } }
}

@Composable
private fun FuentesDe(c: Conflictos, k: Contenido) = Seccion(stringResource(R.string.fuentes)) {
    Secundario(stringResource(R.string.fuente_ucdp, c.version, LARGA.format(c.comprobado)) + k.aviso(Fuente.UCDP))
    Secundario(stringResource(R.string.fuente_gdelt, LARGA.format(k.hasta(Fuente.GDELT))) + k.aviso(Fuente.GDELT))
    Secundario(stringResource(R.string.fuente_sanciones, LARGA.format(k.revisado)))
    Secundario(stringResource(R.string.fuente_elecciones, LARGA.format(k.hasta(Fuente.ELECCIONES))) + k.aviso(Fuente.ELECCIONES))
}
