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
class Paises private constructor(val lista: List<Pais>, private val fipsIgnorados: Set<String>, private val iso2Ignorados: Set<String>) {
    @Serializable
    private class Bruto(val paises: List<Pais>, val fipsIgnorados: Set<String>, val iso2Ignorados: Set<String>)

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

    companion object {
        fun leer(texto: String): Paises = Json.decodeFromString<Bruto>(texto).let { Paises(it.paises, it.fipsIgnorados, it.iso2Ignorados) }
    }
}
