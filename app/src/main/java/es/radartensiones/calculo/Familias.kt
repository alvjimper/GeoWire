package es.radartensiones.calculo

import es.radartensiones.datos.EventoUcdp
import es.radartensiones.datos.PaisUcdp
import kotlin.math.ln
import kotlin.math.roundToInt

/** Conflictos unidos por actores comunes. [id] 0 reúne el resto, que no está relacionado entre sí. */
class Familia(
    val id: Int,
    val color: String,
    val nombre: String,
    val actores: List<String>,
    val muertes: Int,
    val baja: Int,
    val alta: Int,
    val eventos: List<EventoUcdp>,
)

/**
 * Dos conflictos son de la misma familia si comparten un gobierno o un grupo armado.
 *
 * - "Civiles" y los actores sin identificar (`XXX…`) no relacionan nada: no se sabe quiénes son.
 * - El Estado Islámico cuenta por país. Si no, uniría el Congo con Pakistán.
 * - En una coalición solo enlazan los gobiernos de la región donde se combate: Israel y EE. UU.
 *   contra Irán se une a Israel, no a los conflictos de EE. UU. en América.
 */
object Familias {
    const val RESTO = 0
    const val GRIS = "#9DB6BF"

    /**
     * Color fijo por actor, para que un conflicto no cambie de color de un mes a otro.
     * Paleta calculada: los vecinos geográficos se separan al menos 18 (OKLab ×100) y 11 con daltonismo.
     */
    val COLORES = linkedMapOf(
        "Government of Yemen (North Yemen)" to "#04B0A1",
        "Government of Russia (Soviet Union)" to "#F87F99",
        "Government of Pakistan" to "#E0A4EE",
        "Government of Israel" to "#E9D919",
        "Government of Nigeria" to "#D2A408",
        "Government of Sudan" to "#62EAFD",
        "Sinaloa Cartel - Los Mayos" to "#E377FB",
        "JNIM" to "#A3E9A2",
        "Government of DR Congo (Zaire)" to "#A182E9",
        "Government of Ethiopia" to "#7ADA3D",
        "Government of Myanmar (Burma)" to "#6BAD48",
        "Government of Somalia" to "#E1773B",
    )

    private const val ESTADO = "Government of "
    private const val EI = "IS"
    private val TRADUCCION = mapOf(
        EI to "Estado Islámico", "Hamas" to "Hamás", "Hezbollah" to "Hezbolá", "Al-Shabaab" to "Al Shabab",
        "Forces of the Presidential Leadership Council" to "Consejo de Liderazgo Presidencial",
        "Sinaloa Cartel - Los Mayos" to "Cartel de Sinaloa (Los Mayos)",
        "Sinaloa Cartel - Los Chapitos" to "Cartel de Sinaloa (Los Chapitos)",
        "Jalisco Cartel New Generation" to "Cartel Jalisco Nueva Generación",
    )

    private fun identificado(actor: String) = actor.isNotEmpty() && actor != "Civilians" && !actor.startsWith("XXX")

    fun agrupar(eventos: List<EventoUcdp>, ventana: Ventana, paises: List<PaisUcdp>): List<Familia> {
        val activos = eventos.filter { ventana.muertes(it) > 0 }
        val porCodigo = paises.associateBy { it.gw }
        val porNombre = paises.associateBy { it.ucdp }

        fun enlaces(bando: String, e: EventoUcdp): List<String> {
            val miembros = bando.split(", ").filter(::identificado)
            val validos = if (miembros.size < 2) miembros else miembros.filter {
                !it.startsWith(ESTADO) || porNombre[it.removePrefix(ESTADO)]?.region == porCodigo[e.paisGw]?.region
            }
            return validos.map { if (it == EI) "$it/${e.paisGw}" else it }
        }
        fun clave(e: EventoUcdp): String {
            val pais = if (e.bandoA == EI || e.bandoB == EI) "/${e.paisGw}" else ""
            return "#${e.tipo}-${e.conflicto}$pais"
        }

        val padre = HashMap<String, String>()
        fun raiz(x: String): String {
            var r = x
            while (true) r = padre.getOrPut(r) { r }.takeIf { it != r } ?: break
            padre[x] = r
            return r
        }
        val conocidos = activos.associateWith { enlaces(it.bandoA, it) + enlaces(it.bandoB, it) }
        for ((e, actores) in conocidos) for (a in actores) padre[raiz(clave(e))] = raiz(a)

        val grupos = conocidos.keys.groupBy { raiz(clave(it)) }.values
            .map { g -> g to g.sumOf { if (it.situable) ln(1 + ventana.muertes(it)) else 0.0 } }
            .sortedByDescending { it.second }
        val principales = grupos.filter { (g, _) -> g.any { conocidos.getValue(it).isNotEmpty() } }.take(COLORES.size)

        val presentes = principales.map { (g, _) -> g.flatMapTo(HashSet()) { conocidos.getValue(it) } }
        val asignados = presentes.map { actores -> COLORES.keys.firstOrNull { it in actores } }
        // Los colores de conflictos que ya no están entre los mayores quedan libres para los nuevos.
        val libres = ArrayDeque(COLORES.filterKeys { it !in asignados }.values)

        val familias = principales.mapIndexed { i, (g, _) ->
            val color = asignados[i]?.takeIf { asignados.indexOf(it) == i }?.let(COLORES::getValue) ?: libres.removeFirst()
            familia(i + 1, color, nombre(g, porCodigo), g, ventana, porNombre)
        }
        val conColor = principales.flatMapTo(HashSet()) { it.first }
        val resto = activos.filter { it !in conColor }
        return familias.sortedByDescending { it.muertes } + familia(RESTO, GRIS, "", resto, ventana, porNombre)
    }

    private fun familia(
        id: Int, color: String, nombre: String, g: List<EventoUcdp>, ventana: Ventana, porNombre: Map<String, PaisUcdp>,
    ): Familia {
        // En los datos provisionales la estimación alta puede ser menor que la mejor: se toma el rango real.
        fun suma(valor: (EventoUcdp) -> Int) =
            g.sumOf { if (it.mejor == 0) 0.0 else ventana.muertes(it) * valor(it) / it.mejor }.roundToInt()
        return Familia(
            id, color, nombre, actores(g, porNombre),
            muertes = g.sumOf(ventana::muertes).roundToInt(),
            baja = suma { minOf(it.baja, it.mejor, it.alta) },
            alta = suma { maxOf(it.baja, it.mejor, it.alta) },
            eventos = g,
        )
    }

    /** Los cuatro actores con más eventos, en español cuando hay traducción asentada. */
    fun actores(g: List<EventoUcdp>, porNombre: Map<String, PaisUcdp>): List<String> =
        g.flatMap { (it.bandoA.split(", ") + it.bandoB.split(", ")).distinct() }.filter(::identificado)
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4).map { (a, _) ->
                porNombre[a.removePrefix(ESTADO)]?.takeIf { a.startsWith(ESTADO) }?.let { "Gobierno de ${it.nombre}" }
                    ?: TRADUCCION[a] ?: a
            }

    /** Países que reúnen al menos el 3 % de los eventos, de más a menos. */
    private fun nombre(g: List<EventoUcdp>, porCodigo: Map<Int, PaisUcdp>): String {
        val paises = g.groupingBy { it.paisGw }.eachCount().entries
            .filter { it.value >= g.size * 0.03 }.sortedByDescending { it.value }.take(4)
            .map { porCodigo[it.key]?.nombre ?: "país ${it.key}" }
        if (paises.size < 2) return paises.first()
        val ultimo = paises.last()
        return paises.dropLast(1).joinToString(", ") + (if (ultimo.startsWith("I")) " e " else " y ") + ultimo
    }
}
