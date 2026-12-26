package es.radartensiones.mapa

import android.content.Context
import es.radartensiones.calculo.Paso
import es.radartensiones.calculo.Regimen
import es.radartensiones.calculo.Tension
import es.radartensiones.calculo.Tensiones
import es.radartensiones.calculo.Ventana
import es.radartensiones.calculo.citas
import es.radartensiones.calculo.sancionados
import es.radartensiones.calculo.traficos
import es.radartensiones.datos.Base
import es.radartensiones.datos.Estado
import es.radartensiones.datos.Fuente
import es.radartensiones.datos.Indicador
import es.radartensiones.datos.MesUcdp
import es.radartensiones.datos.Pais
import es.radartensiones.datos.Paises
import es.radartensiones.datos.PaisTexto
import es.radartensiones.datos.PaisUcdp
import es.radartensiones.datos.PasoDia
import es.radartensiones.datos.Sancionados
import es.radartensiones.datos.fecha
import es.radartensiones.datos.leerDatos
import es.radartensiones.datos.sincronizador
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

val ESPANOL: Locale = Locale.forLanguageTag("es-ES")
private val json = Json { ignoreUnknownKeys = true }

class Conflictos(val version: String, val comprobado: LocalDate, val ventana: Ventana, val datos: DatosConflictos)

private fun Estado.comprobado() = Instant.ofEpochMilli(exito).atZone(ZoneId.systemDefault()).toLocalDate()
private suspend fun sembrar(contexto: Context) = sincronizador(contexto).sembrar { contexto.leerDatos("semilla.json") }

/** Emite de nuevo cuando la descarga en segundo plano trae un archivo de UCDP nuevo. */
fun conflictos(contexto: Context): Flow<Conflictos> = flow {
    sembrar(contexto)
    val paises = Paises.leer(contexto.leerDatos("paises.json"))
    val datos = Base.de(contexto).datos()
    emitAll(
        datos.observar().mapNotNull { l -> l.firstOrNull { it.fuente == Fuente.UCDP.name } }.distinctUntilChangedBy { it.version }.map { e ->
            val ventana = Ventana.de90Dias(fecha(e.hasta))
            // GEDEvent_v26_0_11.csv: el último archivo da la versión.
            val version = e.version.substringAfterLast("_v").removeSuffix(".csv").replace('_', '.')
            Conflictos(version, e.comprobado(), ventana, prepararConflictos(datos.eventos().map { it.aUcdp() }, ventana, paises.ucdp))
        },
    )
}.flowOn(Dispatchers.Default)

/** Todo lo que no son curvas: capas por país, índice, y los datos de fichas y buscador. */
class Contenido(
    val capas: DatosCapas,
    val paises: Map<String, Pais>,
    /** Por el nombre que usa UCDP en los actores. */
    val ucdp: Map<String, PaisUcdp>,
    val tensiones: Map<String, Tension>,
    val cambios: List<Tension>,
    val meses: Map<Int, List<MesUcdp>>,
    val vinculados: Map<String, Sancionados>,
    val indicadores: Map<String, List<Indicador>>,
    val textos: Map<String, PaisTexto>,
    val transitos: Map<String, List<PasoDia>>,
    val estados: Map<String, Estado>,
    val hoy: LocalDate,
) {
    val revisado: LocalDate = LocalDate.parse(capas.sanciones.first().regimenes.first().revisado)
    val porTension = tensiones.values.sortedWith(compareBy({ -(it.indice?.total ?: -1) }, { it.pais.nombre }))
    fun nombre(iso: String) = paises[iso]?.nombre ?: iso
    fun hasta(f: Fuente): LocalDate = fecha(estados.getValue(f.name).hasta)
}

fun contenido(contexto: Context, hoy: LocalDate): Flow<Contenido> = flow {
    sembrar(contexto)
    val tabla = Paises.leer(contexto.leerDatos("paises.json"))
    val paises = tabla.lista
    val ucdp = tabla.ucdp.associateBy { it.ucdp }
    val regimenes = json.decodeFromString<List<Regimen>>(contexto.leerDatos("regimenes.json"))
    val pasos = json.decodeFromString<List<Paso>>(contexto.leerDatos("pasos.json"))
    val rotulos = contexto.assets.open("mapa/rotulos.geojson").use { it.readBytes().decodeToString() }
    val lugares = json.parseToJsonElement(rotulos).jsonObject.getValue("features").jsonArray.associate { r ->
        val (lon, lat) = r.jsonObject.getValue("geometry").jsonObject.getValue("coordinates").jsonArray.map { it.jsonPrimitive.double }
        val p = r.jsonObject.getValue("properties").jsonObject
        p.getValue("iso").jsonPrimitive.content to
            Lugar(lat, lon, p.getValue("rango").jsonPrimitive.int, p.getValue("marco").jsonArray.map { it.jsonPrimitive.double })
    }
    val datos = Base.de(contexto).datos()
    emitAll(
        datos.observar().filter { it.size == Fuente.entries.size }.distinctUntilChangedBy { l -> l.map { Triple(it.fuente, it.exito, it.fallos) } }.map { estados ->
            val porFuente = estados.associateBy { it.fuente }
            val filas = datos.pasos()
            val t = traficos(filas)
            val sanciones = sancionados(regimenes, hoy)
            val tensiones = Tensiones.calcular(paises, datos.eventos(), fecha(porFuente.getValue(Fuente.UCDP.name).hasta), datos.prensa(), sanciones)
            Contenido(
                DatosCapas(sanciones, citas(datos.elecciones(), hoy), pasos.map { PasoConTrafico(it, t[it.id]) }, lugares),
                paises.associateBy { it.iso }, ucdp, tensiones.associateBy { it.pais.iso }, Tensiones.cambios(tensiones, 6),
                datos.serie().groupBy { it.paisGw }, datos.sancionados().associateBy { it.iso },
                datos.indicadores().groupBy { it.iso }, datos.textos().associateBy { it.iso },
                filas.groupBy { it.paso }.mapValues { (_, f) -> f.sortedBy { it.dia } }, porFuente, hoy,
            )
        },
    )
}.flowOn(Dispatchers.Default)
