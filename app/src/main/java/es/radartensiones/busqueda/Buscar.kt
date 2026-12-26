package es.radartensiones.busqueda

import java.text.Normalizer

private val TILDES = Regex("\\p{Mn}+")
private val SOBRA = Regex("[^a-z0-9 ]")

/** Sin tildes, mayúsculas ni signos: "EE. UU." y "eeuu" son lo mismo. */
fun plano(t: String): String = Normalizer.normalize(t, Normalizer.Form.NFD).replace(TILDES, "").lowercase().replace(SOBRA, "").trim()

/** Primero lo que empieza por el texto, luego las palabras que empiezan por él y al final el resto. */
fun <T> buscar(texto: String, lista: List<T>, nombres: (T) -> List<String>): List<T> {
    val q = plano(texto)
    if (q.isEmpty()) return lista
    fun puesto(n: String) = when {
        n.startsWith(q) || n.replace(" ", "").startsWith(q) -> 0
        " $q" in n -> 1
        q in n -> 2
        else -> 3
    }
    return lista.map { x -> x to nombres(x).minOf { puesto(plano(it)) } }.filter { it.second < 3 }.sortedBy { it.second }.map { it.first }
}
