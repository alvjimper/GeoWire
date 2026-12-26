package es.radartensiones.calculo

import es.radartensiones.datos.Eleccion
import es.radartensiones.datos.PasoDia
import es.radartensiones.datos.dia
import es.radartensiones.datos.fecha
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

/** Régimen de sanciones de la UE o la ONU. Se clasifica a mano en `herramientas/regimenes.py`. */
@Serializable
class Regimen(
    val id: Int, val iso: String, val ambito: String, val nombre: String, val nota: String, val quien: String, val medidas: List<String>,
    val caduca: String?, val url: String, val revisado: String, val prueba: String,
) {
    val contraPais get() = ambito == "pais"

    /** La tabla no se actualiza sola: pasada la fecha, no se puede dar por vigente. */
    fun vigente(hoy: LocalDate) = caduca == null || LocalDate.parse(caduca) >= hoy
}

enum class Trama { PAIS, PERSONAS, SIN_CONFIRMAR }

class Sancionado(val iso: String, val regimenes: List<Regimen>, val trama: Trama)

fun sancionados(regimenes: List<Regimen>, hoy: LocalDate): List<Sancionado> = regimenes.groupBy { it.iso }.map { (iso, r) ->
    val vigentes = r.filter { it.vigente(hoy) }
    val trama = when {
        vigentes.isEmpty() -> Trama.SIN_CONFIRMAR
        vigentes.any { it.contraPais } -> Trama.PAIS
        else -> Trama.PERSONAS
    }
    Sancionado(iso, r.sortedByDescending { it.contraPais }, trama)
}

/** Una cita del calendario. [dias] es nulo si solo se conoce el mes o el año. */
class Cita(val eleccion: Eleccion, val dias: Int?) {
    val fecha: LocalDate = fecha(eleccion.fecha)
    val exacta get() = eleccion.certeza == "dia"

    /** Parte del anillo que ya está cerrada: vacío a un año, completo el día de la votación. */
    val cierre get() = dias?.let { 1f - it.coerceIn(0, 365) / 365f }
}

/** Próximas citas en doce meses, la más cercana primero. Las que solo dan el año van al final. */
fun citas(elecciones: List<Eleccion>, hoy: LocalDate): List<Cita> = elecciones.map { sinRelleno(it, hoy) }.mapNotNull { e ->
    val f = fecha(e.fecha)
    val ultimo = when (e.certeza) {
        "mes" -> f.withDayOfMonth(f.lengthOfMonth())
        "anio" -> LocalDate.of(f.year, 9, 30)
        else -> f
    }
    if (ultimo < hoy || f > hoy.plusMonths(12)) null
    else Cita(e, if (e.certeza == "dia" || e.certeza == "dudosa") ChronoUnit.DAYS.between(hoy, f).toInt() else null)
}.sortedWith(compareBy({ it.eleccion.certeza == "anio" }, { it.fecha }, { it.eleccion.iso }))

/**
 * Cuando solo se sabe el mes, en Wikidata suelen poner su último día (Malasia, Nepal y Guinea Ecuatorial "el 30 de noviembre").
 * A más de dos meses vista se enseña como mes: mejor quedarse corto que dar un día falso.
 */
private fun sinRelleno(e: Eleccion, hoy: LocalDate): Eleccion {
    val f = fecha(e.fecha)
    if (e.certeza != "dia" || f.dayOfMonth != f.lengthOfMonth() || f <= hoy.plusDays(60)) return e
    return Eleccion(e.id, e.iso, e.tipo, dia(f.withDayOfMonth(1)), "mes", "")
}

@Serializable
class Paso(val id: String, val nombre: String, val lat: Double, val lon: Double, val paises: List<String>)

/**
 * Barcos al día por un paso. [semana] y [mes] son medias de los últimos 7 y 28 días; [semanaAntes] y [habitual],
 * las de los mismos días de hace un año (364 días, para comparar los mismos días de la semana).
 */
class Trafico(val hasta: LocalDate, val semana: Double, val semanaAntes: Double, val mes: Double, val habitual: Double) {
    /** Variación en tanto por ciento. Con muy pocos barcos no dice nada. */
    val cambio get() = if (semanaAntes < MINIMO) null else (semana / semanaAntes - 1) * 100

    /** Una semana mala no basta: la caída tiene que durar cuatro. */
    val cae get() = habitual >= MINIMO && mes <= habitual * (1 - CAIDA)

    companion object {
        const val CAIDA = 0.25
        const val MINIMO = 5.0
    }
}

/** Pasos sin una de las dos ventanas completa quedan fuera: no hay con qué comparar. */
fun traficos(filas: List<PasoDia>): Map<String, Trafico> = filas.groupBy { it.paso }.mapNotNull { (paso, f) ->
    val porDia = f.associate { it.dia to it.total }
    val fin = porDia.keys.max()
    fun media(hasta: Int, dias: Int): Double? = (hasta - dias + 1..hasta).mapNotNull(porDia::get).takeIf { it.size == dias }?.average()
    Trafico(
        fecha(fin), media(fin, 7) ?: return@mapNotNull null, media(fin - 364, 7) ?: return@mapNotNull null,
        media(fin, 28) ?: return@mapNotNull null, media(fin - 364, 28) ?: return@mapNotNull null,
    ).let { paso to it }
}.toMap()

enum class TipoBarco { PETROLEROS, CONTENEDORES, GRANELEROS, OTROS }

/** Media de los 7 días que terminan en cada fecha, solo donde la semana está completa. */
fun mediaMovil(filas: List<PasoDia>): List<Pair<Int, Double>> {
    val porDia = filas.associate { it.dia to it.total }
    return porDia.keys.sorted().mapNotNull { d -> (d - 6..d).mapNotNull(porDia::get).takeIf { it.size == 7 }?.let { d to it.average() } }
}

/** Medias de 7 días de los últimos [dias] y de los mismos días de la semana de hace un año. Se detiene en el primer hueco. */
fun comparar(filas: List<PasoDia>, dias: Int): Pair<List<Double>, List<Double>> {
    val m = mediaMovil(filas).toMap()
    val fin = m.keys.maxOrNull() ?: return emptyList<Double>() to emptyList()
    val pares = (0 until dias).map { m[fin - it] to m[fin - it - 364] }.takeWhile { it.first != null && it.second != null }.reversed()
    return pares.map { it.first!! } to pares.map { it.second!! }
}

/** Barcos al día de cada tipo en los últimos 28 días y hace un año, de más a menos. */
fun porTipo(filas: List<PasoDia>): List<Triple<TipoBarco, Double, Double>> {
    val fin = filas.maxOf { it.dia }
    val ahora = filas.filter { it.dia > fin - 28 }
    val antes = filas.filter { it.dia in fin - 364 - 27..fin - 364 }
    if (antes.isEmpty()) return emptyList()
    return listOf<Pair<TipoBarco, (PasoDia) -> Int>>(
        TipoBarco.PETROLEROS to { it.petroleros }, TipoBarco.CONTENEDORES to { it.contenedores }, TipoBarco.GRANELEROS to { it.graneleros }, TipoBarco.OTROS to { it.otros },
    ).map { (t, v) -> Triple(t, ahora.map(v).average(), antes.map(v).average()) }.sortedByDescending { it.third }
}
