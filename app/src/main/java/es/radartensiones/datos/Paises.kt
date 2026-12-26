package es.radartensiones.datos

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Un país y sus códigos en cada fuente. [ingles] sirve para buscar titulares. */
@Serializable
class Pais(
    val iso: String, val nombre: String, val ingles: String, val gw: List<Int>, val ucdp: String, val region: String,
    val fips: List<String>, val iso2: List<String>,
)

/** Única tabla de equivalencias: UCDP usa Gleditsch-Ward, GDELT usa FIPS 10-4 y OpenSanctions, ISO2. */
class Paises private constructor(val lista: List<Pais>, private val fipsIgnorados: Set<String>, private val iso2Ignorados: Set<String>, private val palestina: List<List<List<Double>>>, private val sahara: List<List<List<Double>>>) {
    @Serializable
    private class Bruto(val paises: List<Pais>, val fipsIgnorados: Set<String>, val iso2Ignorados: Set<String>, val palestina: List<List<List<Double>>>, val sahara: List<List<List<Double>>>)

    private val iso = lista.associateBy { it.iso }
    private val gw = lista.flatMap { p -> p.gw.map { it to p } }.toMap()
    private val fips = lista.flatMap { p -> p.fips.map { it to p } }.toMap()
    private val iso2 = lista.flatMap { p -> p.iso2.map { it to p } }.toMap()

    val ucdp = lista.flatMap { p -> p.gw.map { PaisUcdp(it, p.ucdp, p.nombre, p.region) } }

    fun porIso(c: String) = iso[c]
    fun porGw(c: Int) = gw[c]
    fun porFips(c: String) = fips[c]
    fun porIso2(c: String) = iso2[c]
    fun ignoraFips(c: String) = c in fipsIgnorados
    fun ignoraIso2(c: String) = c in iso2Ignorados

    /**
     * UCDP incluye Gaza y Cisjordania en Israel. Aquí cuentan aparte, según la [region] que da UCDP.
     * Solo si no la da (en el mar) o no es conocida se mira el punto: el contorno es aproximado y roza pueblos israelíes.
     */
    /** UCDP incluye también el Sáhara Occidental en Marruecos. */
    fun gwPorLugar(gw: Int, region: String, lat: Double, lon: Double): Int = when {
        gw == MARRUECOS && sahara.any { dentro(it, lat, lon) } -> SAHARA
        gw != ISRAEL -> gw
        region.contains("gaza", true) || region.contains("west bank", true) -> PALESTINA
        region.endsWith("district", true) -> ISRAEL
        else -> if (palestina.any { dentro(it, lat, lon) }) PALESTINA else ISRAEL
    }

    private fun dentro(anillo: List<List<Double>>, lat: Double, lon: Double): Boolean {
        var d = false
        for (i in anillo.indices) {
            val (x1, y1) = anillo[i]
            val (x2, y2) = anillo[(i + 1) % anillo.size]
            if ((y1 > lat) != (y2 > lat) && lon < (x2 - x1) * (lat - y1) / (y2 - y1) + x1) d = !d
        }
        return d
    }

    companion object {
        private const val ISRAEL = 666
        /** Código propio: Gleditsch-Ward no da ninguno a Palestina. */
        const val PALESTINA = 6660
        private const val MARRUECOS = 600
        const val SAHARA = 6000

        fun leer(texto: String): Paises = Json.decodeFromString<Bruto>(texto).let { Paises(it.paises, it.fipsIgnorados, it.iso2Ignorados, it.palestina, it.sahara) }
    }
}
