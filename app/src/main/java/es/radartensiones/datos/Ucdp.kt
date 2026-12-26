package es.radartensiones.datos

import java.time.LocalDate

/**
 * Un evento de violencia organizada de UCDP. [precision] es `where_prec`: 1 exacta, 6 solo el país.
 * No es `data class` a propósito: dos eventos con los mismos valores siguen siendo dos.
 */
class EventoUcdp(
    val lat: Double,
    val lon: Double,
    val mejor: Int,
    val baja: Int,
    val alta: Int,
    val inicio: LocalDate,
    val fin: LocalDate,
    val precision: Int,
    val paisGw: Int,
    /** 1 con un Estado, 2 entre grupos no estatales, 3 contra civiles. */
    val tipo: Int = 1,
    /** Solo es único dentro de su [tipo]: UCDP repite números entre tipos distintos. */
    val conflicto: Int = 0,
    val bandoA: String = "",
    val bandoB: String = "",
) {
    /** Los resúmenes nacionales se sitúan en el centro del país: no es un lugar real y no se dibuja. */
    val situable get() = precision <= 5
}

/** País según UCDP: [gw] es el código Gleditsch-Ward y [ucdp] el nombre que usa en los actores. */
class PaisUcdp(val gw: Int, val ucdp: String, val nombre: String, val region: String)

/** Archivo de UCDP Candidate: un mes suelto o un acumulado desde enero. Las fechas son el día 1 y el último. */
class ArchivoUcdp(val url: String, val desde: LocalDate, val hasta: LocalDate) {
    val nombre get() = url.substringAfterLast('/')
    val acumulado get() = desde.month != hasta.month
}

class LoteUcdp(val hasta: LocalDate, val archivos: List<String>, val eventos: List<Evento>, val serie: List<MesUcdp>)

object Ucdp {
    const val PAGINA = "https://ucdp.uu.se/downloads/"
    const val DIAS = 180L
    const val MESES = 12L
    private const val MINIMO_AL_MES = 500
    private val ENLACE = Regex("""https?://ucdp\.uu\.se/downloads/candidateged/GEDEvent_v(\d\d)_(\d+)_(\d+)(?:_(\d+))?\.csv""")

    fun archivos(html: String): List<ArchivoUcdp> = ENLACE.findAll(html).distinctBy { it.value }.map {
        val (a, b, c, d) = it.destructured
        val anio = 2000 + a.toInt()
        // v26_01_26_09: de enero a septiembre. v26_0_11: solo noviembre.
        val hasta = LocalDate.of(anio, (d.ifEmpty { c }).toInt(), 1)
        val desde = if (d.isEmpty()) hasta else LocalDate.of(anio, b.toInt(), 1)
        ArchivoUcdp(it.value, desde, hasta.plusMonths(1).minusDays(1))
    }.sortedWith(compareBy({ it.hasta }, { !it.acumulado })).toList()

    /** Devuelve null si no hay ningún archivo nuevo. */
    suspend fun bajar(red: Red, paises: Paises, procesados: Set<String>, eventos: List<Evento>, serie: List<MesUcdp>, hastaPrevio: LocalDate): LoteUcdp? {
        val todos = archivos(red.texto(PAGINA))
        exigir(todos.isNotEmpty()) { "la página de UCDP no enlaza ningún archivo" }
        val nuevos = todos.filter { it.nombre !in procesados }
        if (nuevos.isEmpty()) return null
        val leidos = nuevos.map { a -> a to red.abrir(a.url) { leer(it, paises) } }
        for ((a, filas) in leidos) {
            val meses = a.hasta.monthValue - a.desde.monthValue + 1
            exigir(filas.size >= MINIMO_AL_MES * meses) { "${a.nombre} solo trae ${filas.size} eventos" }
        }
        return combinar(leidos, eventos, serie, todos.map { it.nombre }, hastaPrevio)
    }

    fun leer(entrada: java.io.InputStream, paises: Paises): List<Evento> = Csv.leer(entrada) { c ->
        val i = listOf(
            "id", "latitude", "longitude", "best", "low", "high", "date_start", "date_end", "where_prec", "country_id",
            "type_of_violence", "conflict_new_id", "side_a", "side_b", "adm_1",
        ).map(c::columna)
        c.filas().map { f ->
            fun n(k: Int) = f[i[k]].trim()
            val gw = n(9).toInt()
            // Un código desconocido detiene la carga: es mejor que perder muertes sin avisar.
            exigir(paises.porGw(gw) != null) { "código de país de UCDP sin asignar: $gw" }
            val lat = n(1).toDouble()
            val lon = n(2).toDouble()
            Evento(
                n(0).toInt(), lat, lon, n(3).toInt(), n(4).toInt(), n(5).toInt(),
                dia(n(6).take(10)), dia(n(7).take(10)), n(8).toInt(), paises.gwPorLugar(gw, f[i[14]], lat, lon), n(10).toInt(), n(11).toInt(), n(12), n(13),
            )
        }.toList()
    }

    /** Une lo guardado con los archivos nuevos y recorta a las ventanas fijas. El archivo más reciente gana. */
    fun combinar(
        leidos: List<Pair<ArchivoUcdp, List<Evento>>>, previos: List<Evento>, serie: List<MesUcdp>, nombres: List<String>,
        hastaPrevio: LocalDate = LocalDate.MIN,
    ): LoteUcdp {
        val porId = LinkedHashMap<Int, Evento>()
        previos.associateByTo(porId) { it.id }
        for ((archivo, filas) in leidos) {
            val a = archivo.desde.toEpochDay().toInt()
            val b = archivo.hasta.toEpochDay().toInt()
            // Un archivo rehace sus meses: lo que ya no trae, UCDP lo ha retirado.
            porId.values.removeAll { it.fin in a..b && it.fin - it.inicio < 31 && it.inicio >= a }
            filas.associateByTo(porId) { it.id }
        }
        // La fecha la dan los archivos: algún evento termina después del mes publicado.
        val hasta = maxOf(leidos.maxOf { it.first.hasta }, hastaPrevio)
        val desde = hasta.minusDays(DIAS - 1)

        // Se recalculan los meses que se conocen enteros; los anteriores se conservan.
        val primerCompleto = desde.withDayOfMonth(1).let { if (desde.dayOfMonth == 1) it else it.plusMonths(1) }
        val rehacer = minOf(primerCompleto, leidos.filter { it.first.acumulado || previos.isEmpty() }.minOfOrNull { it.first.desde } ?: primerCompleto)
        val primerMes = hasta.withDayOfMonth(1).minusMonths(MESES - 1)
        val nueva = serie.filter { mes(it.mes) >= primerMes && mes(it.mes) < rehacer } + porMeses(porId.values, maxOf(rehacer, primerMes), hasta)

        val d = desde.toEpochDay().toInt()
        val h = hasta.toEpochDay().toInt()
        return LoteUcdp(hasta, nombres, porId.values.filter { it.fin >= d && it.inicio <= h }, nueva)
    }

    private fun mes(m: Int): LocalDate = LocalDate.of(m / 100, m % 100, 1)

    /** Muertes por país y mes. Un evento de varios días se reparte por igual entre ellos. */
    private fun porMeses(eventos: Collection<Evento>, desde: LocalDate, hasta: LocalDate): List<MesUcdp> {
        val suma = HashMap<Pair<Int, Int>, DoubleArray>()
        for (e in eventos) {
            var m = maxOf(LocalDate.ofEpochDay(e.inicio.toLong()).withDayOfMonth(1), desde)
            val dias = e.fin - e.inicio + 1.0
            while (m <= hasta && m.toEpochDay() <= e.fin) {
                val a = maxOf(m.toEpochDay().toInt(), e.inicio)
                val b = minOf(m.plusMonths(1).toEpochDay().toInt() - 1, e.fin)
                val parte = (b - a + 1) / dias
                val s = suma.getOrPut(e.paisGw to m.year * 100 + m.monthValue) { DoubleArray(3) }
                // En los datos provisionales la estimación alta puede ser menor que la mejor.
                s[0] += parte * e.mejor
                s[1] += parte * minOf(e.baja, e.mejor, e.alta)
                s[2] += parte * maxOf(e.baja, e.mejor, e.alta)
                m = m.plusMonths(1)
            }
        }
        return suma.map { (k, s) -> MesUcdp(k.first, k.second, Math.round(s[0]).toInt(), Math.round(s[1]).toInt(), Math.round(s[2]).toInt()) }
            .sortedWith(compareBy({ it.paisGw }, { it.mes }))
    }
}
