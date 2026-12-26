package es.radartensiones.datos

import java.io.File
import kotlinx.serialization.json.Json

/** La copia inicial de la app: datos reales y fechados para los tests. */
object Real {
    val paises = Paises.leer(File("src/main/assets/datos/paises.json").readText())
    val semilla by lazy { Json.decodeFromString<Semilla>(File("src/main/assets/datos/semilla.json").readText()) }
    val eventos by lazy { semilla.eventos.map { it.aUcdp() } }
    val hasta by lazy { fecha(semilla.estados.first { it.fuente == Fuente.UCDP.name }.hasta) }
}
