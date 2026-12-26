package es.radartensiones.calculo

import es.radartensiones.datos.Evento
import es.radartensiones.datos.Pais
import es.radartensiones.datos.PrensaDia
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import es.radartensiones.calculo.ConfigIndice as C

enum class Componente(val peso: Int) {
    VIOLENCIA(C.PESO_VIOLENCIA), CAMBIO(C.PESO_CAMBIO), PRENSA(C.PESO_PRENSA), SANCIONES(C.PESO_SANCIONES)
}

/** Muertes en los últimos 90 días y en los 90 anteriores. [baja] y [alta] son el rango de los últimos. */
class Muertes(val ahora: Double, val baja: Double, val alta: Double, val antes: Double) {
    val variacion get() = if (antes < 1) null else (ahora / antes - 1) * 100
}

/** Parte de los eventos de prensa que son de conflicto: última semana y media de 28 días del propio país. */
class SenalPrensa(val semana: Double, val habitual: Double, mundial: Double) {
    /**
     * De 0 (como siempre) a 1. En un país en calma la proporción es tan baja que cualquier suceso la dobla:
     * por eso el aumento se mide, como mínimo, contra la media mundial.
     */
    val fuerza = maxOf(habitual, mundial).let { if (it == 0.0) 0.0 else ((semana - habitual) / it / C.PRENSA_MAXIMO).coerceIn(0.0, 1.0) }
}

/** [valores] van de 0 a 1; nulo es que falta el dato, que no es lo mismo que cero. */
class Indice(valores: Map<Componente, Double?>) {
    private val pesos = Componente.entries.filter { valores[it] != null }.sumOf { it.peso }

    /** Puntos que aporta cada componente, ya repartidos entre los que hay. Su suma es exactamente el [total]. */
    val puntos: Map<Componente, Int?> = Componente.entries.associateWith { c -> valores[c]?.let { (100.0 * c.peso * it / pesos).roundToInt() } }
    val total = puntos.values.sumOf { it ?: 0 }.coerceAtMost(100)
    val parcial = pesos < 100
    val tramo = C.TRAMOS.last { it.first <= total }.second

    /** Máximo que podía aportar [c]. Crece si falta otro componente. */
    fun maximo(c: Componente) = (100.0 * c.peso / pesos).roundToInt()
}

class Tension(val pais: Pais, val muertes: Muertes?, val prensa: SenalPrensa?, val regimen: Boolean, val indice: Indice?)

object Tensiones {
    /** Los que más suben o bajan en muertes respecto a los 90 días anteriores, sin los de cifras mínimas. */
    fun cambios(t: List<Tension>, cuantos: Int): List<Tension> = t.filter { x -> x.muertes?.let { maxOf(it.ahora, it.antes) >= C.CAMBIO_MINIMO } == true }
        .sortedByDescending { x -> x.muertes!!.let { abs(ln((it.ahora + C.CAMBIO_COLCHON) / (it.antes + C.CAMBIO_COLCHON))) } }.take(cuantos)

    /** UCDP cubre un país si tiene código Gleditsch-Ward: sin eventos son cero muertes. Sin código, no hay dato. */
    fun calcular(paises: List<Pais>, eventos: List<Evento>, hasta: LocalDate, prensa: List<PrensaDia>, sanciones: List<Sancionado>): List<Tension> {
        val ahora = Ventana.de90Dias(hasta)
        val antes = Ventana.de90Dias(ahora.desde.minusDays(1))
        val porGw = HashMap<Int, DoubleArray>()
        for (x in eventos) {
            val e = x.aUcdp()
            val s = porGw.getOrPut(x.paisGw) { DoubleArray(4) }
            val parte = ahora.parte(e)
            s[0] += parte * e.mejor
            s[1] += parte * minOf(e.baja, e.mejor, e.alta)
            s[2] += parte * maxOf(e.baja, e.mejor, e.alta)
            s[3] += antes.muertes(e)
        }
        val porIso = prensa.groupBy { it.iso }
        val ultimo = prensa.maxOfOrNull { it.dia } ?: 0
        val mundial = prensa.sumOf { it.conflicto } / prensa.sumOf { it.total }.coerceAtLeast(1).toDouble()
        val contraPais = sanciones.filter { it.trama == Trama.PAIS }.map { it.iso }.toSet()
        return paises.map { p ->
            val m = if (p.gw.isEmpty()) null else DoubleArray(4) { i -> p.gw.sumOf { porGw[it]?.get(i) ?: 0.0 } }.let { Muertes(it[0], it[1], it[2], it[3]) }
            val s = senal(porIso[p.iso].orEmpty(), ultimo, mundial)
            val r = p.iso in contraPais
            Tension(p, m, s, r, indice(m, s, r))
        }
    }

    fun senal(dias: List<PrensaDia>, ultimo: Int, mundial: Double): SenalPrensa? {
        val total = dias.sumOf { it.total }
        val semana = dias.filter { it.dia > ultimo - C.PRENSA_DIAS }
        if (total < C.PRENSA_MINIMO || semana.sumOf { it.total } == 0) return null
        return SenalPrensa(semana.sumOf { it.conflicto } / semana.sumOf { it.total }.toDouble(), dias.sumOf { it.conflicto } / total.toDouble(), mundial)
    }

    fun indice(m: Muertes?, s: SenalPrensa?, contraPais: Boolean): Indice? = if (m == null) null else Indice(
        mapOf(
            Componente.VIOLENCIA to (ln(1 + m.ahora) / ln(1 + C.MUERTES_MAXIMO)).coerceAtMost(1.0),
            Componente.CAMBIO to if (m.ahora < C.CAMBIO_MINIMO) 0.0
            else (ln((m.ahora + C.CAMBIO_COLCHON) / (m.antes + C.CAMBIO_COLCHON)) / ln(C.CAMBIO_MAXIMO)).coerceIn(0.0, 1.0),
            Componente.PRENSA to s?.fuerza,
            Componente.SANCIONES to if (contraPais) 1.0 else 0.0,
        ),
    )
}
