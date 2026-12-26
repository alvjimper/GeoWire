package es.radartensiones.calculo

import es.radartensiones.datos.Canal
import es.radartensiones.datos.Noticia
import java.text.Normalizer

/** La misma noticia en uno o varios medios. [primera] es la más reciente. */
class Suceso(val noticias: List<Noticia>) {
    val primera get() = noticias.first()
    val medios get() = noticias.map { Canal.valueOf(it.canal).medio }.distinct()
    val paises: List<String> get() = noticias.flatMap { it.paises.split(',') }.filter { it.isNotEmpty() }.distinct()
}

object Actualidad {
    /** Palabras compartidas, sobre el titular más corto, para dar dos titulares por la misma noticia. */
    private const val PARECIDO = 0.5
    private const val MINIMO = 3
    private val TILDES = Regex("\\p{M}+")
    private val CORTE = Regex("[^\\p{L}\\p{N}]+")
    private val VACIAS = setOf("para", "como", "sobre", "tras", "entre", "desde", "with", "after", "over", "from", "that", "says", "this", "will", "contra", "ante", "este", "esta", "dice", "against")

    private fun palabras(t: String) = CORTE.split(TILDES.replace(Normalizer.normalize(t.lowercase(), Normalizer.Form.NFD), ""))
        .filter { it.length > 3 && it !in VACIAS }.toSet()

    /** Solo une titulares del mismo idioma, de medios distintos y con algún país en común. */
    fun agrupar(noticias: List<Noticia>): List<Suceso> {
        class Grupo(val lista: MutableList<Noticia>, val palabras: Set<String>, val paises: Set<String>, val ingles: Boolean)
        val grupos = ArrayList<Grupo>()
        for (n in noticias.filter { it.canal != Canal.LEMMY.name }.sortedByDescending { it.momento }) {
            val p = palabras(n.titulo)
            val paises = n.paises.split(',').filter { it.isNotEmpty() }.toSet()
            val ingles = Canal.valueOf(n.canal).ingles
            val g = grupos.firstOrNull { g ->
                val comunes = g.palabras.count { it in p }
                g.ingles == ingles && g.lista.none { it.canal == n.canal } && g.paises.any { it in paises } &&
                    comunes >= MINIMO && comunes >= PARECIDO * minOf(g.palabras.size, p.size)
            }
            if (g != null) g.lista += n else grupos += Grupo(mutableListOf(n), p, paises, ingles)
        }
        return grupos.map { Suceso(it.lista) }
    }

    /**
     * Comienzos de palabra que delatan un asunto de conflicto, seguridad, diplomacia o política. Un filtro simple y visible:
     * puede dejar fuera algún titular, que seguirá en la ficha de su país.
     */
    private val ASUNTOS = Regex(
        "\\b(" + listOf(
            "guerra", "ataque", "ataca", "atac", "misil", "bombarde", "dron(es)?\\b", "tregua", "alto el fuego", "ejercito", "militar", "soldado", "tropa", "ofensiva", "rebelde", "insurgen", "terroris", "yihad",
            "atentad", "explosi", "rehen", "secuestr", "refugiad", "desplazad", "sancion", "arancel", "embargo", "bloqueo", "nuclear", "invasi", "invad", "ocupacion", "golpe de estado", "protest", "disturbio", "represi",
            "eleccion", "electoral", "referend", "presidente", "primer ministr", "gobierno", "parlament", "ministr", "canciller", "diplom", "embajad", "cumbre", "negocia", "acuerdo", "tratado", "otan", "onu\\b", "union europea",
            "frontera", "crimen", "genocid", "masacre", "hambruna", "humanitari", "buque", "armad", "arma(s)?\\b", "espi(a|on)", "ciberataque", "opositor", "oposicion", "preso politico", "derechos humanos", "conflicto", "tension", "defensa", "politic", "violen",
            "war(s|ship|ships|fare|ring)?\\b", "attack", "strike", "missile", "bomb", "drone", "ceasefire", "truce", "army", "militar", "soldier", "troop", "offensive", "rebel", "militant", "militia", "jihad", "terror", "blast",
            "hostage", "kidnap", "refugee", "displaced", "tariff", "blockade", "invasion", "invade", "coup\\b", "riot", "crackdown", "election", "vote[sd]?\\b", "president", "prime minister", "government", "minister",
            "diplomat", "embassy", "summit", "talks", "treaty", "nato\\b", "border", "genocide", "massacre", "famine", "navy", "weapon", "arms\\b", "spy", "spies", "sabotage", "cyber", "opposition", "human rights", "conflict", "regime", "airspace", "security", "sanction", "defen[cs]e", "ousted", "fight for",
        ).joinToString("|") + ")",
    )

    fun esAsunto(titulo: String) = ASUNTOS.containsMatchIn(TILDES.replace(Normalizer.normalize(titulo.lowercase(), Normalizer.Form.NFD), ""))

    /** Lo que se enseña en el inicio: nombra algún país y trata de conflicto, seguridad, diplomacia o política. */
    fun ultimaHora(noticias: List<Noticia>) = agrupar(noticias.filter { it.paises.isNotEmpty() && esAsunto(it.titulo) })

    fun de(iso: String, noticias: List<Noticia>) = agrupar(noticias.filter { ",$iso," in it.paises })

    fun comunidad(noticias: List<Noticia>, iso: String? = null) =
        noticias.filter { it.canal == Canal.LEMMY.name && if (iso == null) it.paises.isNotEmpty() && esAsunto(it.titulo) else ",$iso," in it.paises }.sortedByDescending { it.votos }
}
