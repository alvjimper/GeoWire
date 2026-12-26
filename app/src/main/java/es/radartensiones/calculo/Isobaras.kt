package es.radartensiones.calculo

import es.radartensiones.datos.EventoUcdp
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/** Intervalo de fechas con ambos extremos incluidos. */
data class Ventana(val desde: LocalDate, val hasta: LocalDate) {
    val dias get() = ChronoUnit.DAYS.between(desde, hasta).toInt() + 1

    /** Muertes (mejor estimación) dentro de la ventana. */
    fun muertes(e: EventoUcdp): Double = e.mejor * parte(e)

    /** Parte del evento que cae en la ventana. Uno de varios días se reparte por igual entre ellos. */
    fun parte(e: EventoUcdp): Double {
        val a = maxOf(e.inicio, desde)
        val b = minOf(e.fin, hasta)
        if (a > b) return 0.0
        return (ChronoUnit.DAYS.between(a, b) + 1.0) / (ChronoUnit.DAYS.between(e.inicio, e.fin) + 1.0)
    }

    companion object {
        fun de90Dias(hasta: LocalDate) = Ventana(hasta.minusDays(89), hasta)
    }
}

data class Punto(val lat: Double, val lon: Double)

/** [nivel] va de 0 (exterior) a `NIVELES.lastIndex` (interior). */
class Curva(val nivel: Int, val puntos: List<Punto>)

/**
 * Curvas de igual densidad de eventos UCDP, como las isobaras de un mapa del tiempo.
 * Cada evento pesa ln(1 + muertes) y se reparte con una campana gaussiana medida en
 * kilómetros sobre la esfera, para que un foco mida lo mismo en Sudán que en Ucrania.
 */
object Isobaras {
    /** Peso por cada 100.000 km². Fijos, para que el mapa sea comparable entre meses. */
    val NIVELES = doubleArrayOf(2.0, 5.0, 12.0, 28.0, 65.0, 150.0)

    private const val SIGMA_KM = 180.0
    private const val ALCANCE_KM = SIGMA_KM * 3.6
    private const val RADIO_TIERRA_KM = 6371.0
    private const val PASO = 0.5

    /** En grados. Un anillo menor parecería un evento suelto. */
    private const val ALTO_MINIMO = 0.9
    private const val LAT_MIN = -60.0
    private const val COLUMNAS = 721
    private const val FILAS = 285

    fun calcular(eventos: List<EventoUcdp>, ventana: Ventana): List<Curva> {
        val rejilla = densidad(eventos, ventana)
        return NIVELES.indices.flatMap { n -> contornos(rejilla, NIVELES[n]).map { Curva(n, suavizar(it)) } }
    }

    private fun densidad(eventos: List<EventoUcdp>, ventana: Ventana): Array<DoubleArray> {
        val rejilla = Array(FILAS) { DoubleArray(COLUMNAS) }
        val rad = PI / 180
        val norma = 1e5 / (2 * PI * SIGMA_KM * SIGMA_KM)
        val alcanceLat = ALCANCE_KM / RADIO_TIERRA_KM / rad
        for (e in eventos) {
            if (!e.situable) continue
            val peso = ln(1 + ventana.muertes(e)) * norma
            if (peso == 0.0) continue
            val f0 = ceil((e.lat - alcanceLat - LAT_MIN) / PASO).toInt().coerceAtLeast(0)
            val f1 = ((e.lat + alcanceLat - LAT_MIN) / PASO).toInt().coerceAtMost(FILAS - 1)
            for (f in f0..f1) {
                val lat = LAT_MIN + f * PASO
                val cosenos = cos(lat * rad) * cos(e.lat * rad)
                val alcanceLon = alcanceLat / maxOf(0.05, minOf(cos(lat * rad), cos(e.lat * rad))) + PASO
                val c0 = ceil((e.lon - alcanceLon + 180) / PASO).toInt()
                val c1 = ((e.lon + alcanceLon + 180) / PASO).toInt()
                val sLat = sin((lat - e.lat) * rad / 2)
                for (c in c0..c1) {
                    val sLon = sin((c * PASO - 180 - e.lon) * rad / 2)
                    val arco = 2 * RADIO_TIERRA_KM * kotlin.math.asin(kotlin.math.sqrt(sLat * sLat + cosenos * sLon * sLon))
                    if (arco < ALCANCE_KM) {
                        val v = peso * exp(-arco * arco / (2 * SIGMA_KM * SIGMA_KM))
                        val col = Math.floorMod(c, COLUMNAS - 1)
                        rejilla[f][col] += v
                        if (col == 0) rejilla[f][COLUMNAS - 1] += v // ±180° es el mismo meridiano
                    }
                }
            }
        }
        return rejilla
    }

    /** Marching squares. Cada cruce se identifica por la arista de la rejilla, así los tramos encajan exactos. */
    private fun contornos(r: Array<DoubleArray>, nivel: Double): List<List<Punto>> {
        val vecinos = HashMap<Int, IntArray>()
        fun horizontal(f: Int, c: Int) = (f * COLUMNAS + c) * 2
        fun vertical(f: Int, c: Int) = (f * COLUMNAS + c) * 2 + 1
        fun unir(a: Int, b: Int) {
            for ((x, y) in listOf(a to b, b to a)) {
                val v = vecinos.getOrPut(x) { intArrayOf(-1, -1) }
                if (v[0] < 0) v[0] = y else v[1] = y
            }
        }
        for (f in 0 until FILAS - 1) for (c in 0 until COLUMNAS - 1) {
            val so = r[f][c] >= nivel
            val se = r[f][c + 1] >= nivel
            val ne = r[f + 1][c + 1] >= nivel
            val no = r[f + 1][c] >= nivel
            if (so == se && se == ne && ne == no) continue
            val sur = horizontal(f, c)
            val norte = horizontal(f + 1, c)
            val oeste = vertical(f, c)
            val este = vertical(f, c + 1)
            val cruces = buildList {
                if (so != se) add(sur)
                if (se != ne) add(este)
                if (ne != no) add(norte)
                if (no != so) add(oeste)
            }
            if (cruces.size == 2) {
                unir(cruces[0], cruces[1])
            } else {
                val centro = (r[f][c] + r[f][c + 1] + r[f + 1][c] + r[f + 1][c + 1]) / 4 >= nivel
                if (centro == so) { unir(sur, este); unir(norte, oeste) } else { unir(sur, oeste); unir(norte, este) }
            }
        }

        fun punto(arista: Int): Punto {
            val f = arista / 2 / COLUMNAS
            val c = arista / 2 % COLUMNAS
            val a = r[f][c]
            return if (arista % 2 == 0) {
                Punto(LAT_MIN + f * PASO, (c + (nivel - a) / (r[f][c + 1] - a)) * PASO - 180)
            } else {
                Punto(LAT_MIN + (f + (nivel - a) / (r[f + 1][c] - a)) * PASO, c * PASO - 180)
            }
        }

        val vistos = HashSet<Int>()
        val curvas = ArrayList<List<Punto>>()
        // Primero las líneas abiertas (cortadas en el borde del mapa) y luego los anillos.
        for (inicio in vecinos.keys.sortedBy { vecinos.getValue(it)[1] >= 0 }) {
            if (inicio in vistos) continue
            val linea = ArrayList<Punto>()
            var actual = inicio
            while (true) {
                vistos += actual
                linea += punto(actual)
                actual = vecinos.getValue(actual).firstOrNull { it >= 0 && it !in vistos } ?: break
            }
            if (inicio in vecinos.getValue(actual) && linea.size > 2) linea += linea.first()
            if (linea.size >= 4 && linea.maxOf { it.lat } - linea.minOf { it.lat } >= ALTO_MINIMO) curvas += linea
        }
        return curvas
    }

    /** Dos pasadas de Chaikin: redondea las esquinas sin inventar formas. */
    private fun suavizar(puntos: List<Punto>): List<Punto> {
        var p = puntos
        val cerrada = p.first() == p.last()
        repeat(2) {
            val s = ArrayList<Punto>(p.size * 2)
            if (!cerrada) s += p.first()
            for (i in 0 until p.size - 1) {
                val (a, b) = p[i] to p[i + 1]
                s += Punto(a.lat * .75 + b.lat * .25, a.lon * .75 + b.lon * .25)
                s += Punto(a.lat * .25 + b.lat * .75, a.lon * .25 + b.lon * .75)
            }
            s += if (cerrada) s.first() else p.last()
            p = s
        }
        return p
    }
}
