package es.radartensiones.datos

import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Copia real y fechada que viaja en la app para la primera apertura. */
@Serializable
class Semilla(
    val eventos: List<Evento>, val serie: List<MesUcdp>, val prensa: List<PrensaDia>, val sancionados: List<Sancionados>,
    val elecciones: List<Eleccion>, val pasos: List<PasoDia>, val indicadores: List<Indicador>, val textos: List<PaisTexto>,
    val estados: List<Estado>,
)

/** [cada] y [margen] en días. Pasado [margen] desde el último dato, la fuente figura como atrasada. */
enum class Fuente(val cada: Int, val margen: Int, val soloWifi: Boolean) {
    UCDP(1, 75, true),
    GDELT(1, 4, true),
    OPENSANCTIONS(30, 45, true),
    ELECCIONES(7, 21, false),
    PORTWATCH(3, 21, false),
    BASICOS(30, 90, false),
}

enum class Situacion { OK, ATRASADA, CAIDA }

/** Un tropiezo suelto no cuenta como caída: hacen falta dos seguidos. */
fun Estado.situacion(hoy: LocalDate): Situacion = when {
    fallos >= 2 -> Situacion.CAIDA
    diasEntre(fecha(hasta), hoy) > Fuente.valueOf(fuente).margen -> Situacion.ATRASADA
    else -> Situacion.OK
}

class Sincronizador(private val base: Base, private val paises: Paises, private val red: Red = RedHttp, private val reloj: Clock = Clock.systemDefaultZone()) {
    private class Exito(val hasta: Int, val version: String = "", val aviso: String = "")

    private val datos = base.datos()
    private val hoy get() = LocalDate.now(reloj)

    /** Carga la copia inicial si la base está vacía. */
    suspend fun sembrar(leer: () -> String) = turno.withLock {
        if (datos.estados().isEmpty()) {
            val s = Json.decodeFromString<Semilla>(leer())
            base.transaccion {
                ponerEventos(s.eventos); ponerSerie(s.serie); ponerPrensa(s.prensa); ponerSancionados(s.sancionados)
                ponerElecciones(s.elecciones); ponerPasos(s.pasos); ponerIndicadores(s.indicadores); ponerTextos(s.textos)
                s.estados.forEach { ponerEstado(it) }
            }
        }
    }

    /** Actualiza lo que toca. Un fallo en una fuente no afecta a las demás. Devuelve las que han fallado. */
    suspend fun actualizar(fuentes: Collection<Fuente>, forzar: Boolean = false): List<Fuente> = turno.withLock {
        val estados = datos.estados().associateBy { it.fuente }
        fuentes.filterNot { f ->
            val e = estados[f.name] ?: Estado(f.name, 0, 0, 0)
            val ahora = reloj.millis()
            // Dos horas de margen: la tarea diaria no siempre se lanza a la misma hora.
            val reciente = e.fallos == 0 && ahora - e.exito in 0 until f.cada * DIA - 2 * HORA
            if (reciente && !forzar) return@filterNot true
            try {
                val r = ejecutar(f, e)
                datos.ponerEstado(Estado(f.name, ahora, ahora, r.hasta, r.version, aviso = r.aviso))
                true
            } catch (x: Exception) {
                if (!esFalloDeFuente(x)) throw x
                datos.ponerEstado(e.copy(intento = ahora, fallos = e.fallos + 1, error = x.message ?: x.javaClass.simpleName))
                false
            }
        }
    }

    private suspend fun ejecutar(f: Fuente, e: Estado): Exito = when (f) {
        Fuente.UCDP -> {
            val lote = Ucdp.bajar(red, paises, e.version.split(',').toSet(), datos.eventos(), datos.serie(), fecha(e.hasta))
            if (lote == null) Exito(e.hasta, e.version) else {
                base.transaccion { quitarEventos(); ponerEventos(lote.eventos); quitarSerie(); ponerSerie(lote.serie) }
                Exito(dia(lote.hasta), lote.archivos.joinToString(","))
            }
        }
        Fuente.GDELT -> gdelt()
        Fuente.OPENSANCTIONS -> {
            val l = OpenSanctions.bajar(red, paises, e.version.toIntOrNull() ?: 0)
            base.transaccion { quitarSancionados(); ponerSancionados(l.filas) }
            Exito(l.hasta, l.total.toString(), aviso(l.sinAsignar))
        }
        Fuente.ELECCIONES -> {
            val l = Elecciones.bajar(red, paises, hoy)
            base.transaccion { quitarElecciones(); ponerElecciones(l) }
            Exito(dia(hoy))
        }
        Fuente.PORTWATCH -> {
            val l = PortWatch.bajar(red, hoy, e.hasta)
            base.transaccion { quitarPasos(); ponerPasos(l) }
            Exito(l.maxOf { it.dia })
        }
        Fuente.BASICOS -> {
            val l = Basicos.bajar(red, paises)
            base.transaccion { quitarIndicadores(); ponerIndicadores(l.indicadores); quitarTextos(); ponerTextos(l.textos) }
            Exito(dia(hoy))
        }
    }

    /** Hasta 7 días por vez, empezando por el más reciente. Cada día se guarda por separado. */
    private suspend fun gdelt(): Exito {
        val raros = HashMap<String, Int>()
        for (d in Gdelt.faltan(datos.diasPrensa(), hoy).take(7)) {
            val lote = try {
                Gdelt.bajar(red, paises, d)
            } catch (x: ErrorHttp) {
                if (x.codigo == 404) continue // Aún no publicado, o un día que GDELT nunca publicó.
                throw x
            }
            lote.sinAsignar.forEach { (k, v) -> raros.merge(k, v, Int::plus) }
            base.transaccion { ponerPrensa(lote.filas); recortarPrensa(Gdelt.DIAS) }
        }
        return Exito(datos.diasPrensa().maxOrNull() ?: throw Anomalia("GDELT no ha publicado ningún día"), aviso = aviso(raros))
    }

    private fun aviso(raros: Map<String, Int>) = if (raros.isEmpty()) "" else "Códigos de país sin asignar: $raros"

    /** Al abrir una ficha. Los titulares se renuevan cada 3 horas y el resumen, cada 30 días. */
    suspend fun abrirFicha(iso: String): Boolean {
        val pais = paises.porIso(iso) ?: return false
        val ahora = reloj.millis()
        val previo = datos.abierto(iso)
        base.transaccion { ponerAbierto(Abierto(iso, ahora, previo?.titulares ?: 0)); recortarAbiertos(FICHAS); limpiarTitulares(); limpiarResumenes() }
        var bien = true
        suspend fun intentar(bloque: suspend () -> Unit) = try { bloque() } catch (x: Exception) { if (!esFalloDeFuente(x)) throw x; bien = false }
        val articulo = datos.texto(iso)?.articulo.orEmpty()
        if (articulo.isNotEmpty() && ahora - (datos.resumen(iso)?.descargado ?: 0) > 30 * DIA) intentar {
            datos.ponerResumen(Ficha.leerResumen(red.texto(Ficha.urlResumen(articulo)), iso, ahora))
        }
        if (ahora - (previo?.titulares ?: 0) > 3 * HORA) intentar {
            val t = Ficha.leerTitulares(red.texto(Ficha.urlTitulares(pais)), pais, paises)
            base.transaccion { quitarTitulares(iso); ponerTitulares(t); ponerAbierto(Abierto(iso, ahora, ahora)) }
        }
        return bien
    }

    companion object {
        const val FICHAS = 20
        private const val HORA = 3_600_000L
        private const val DIA = 24 * HORA

        /** La copia inicial y las dos tareas de fondo nunca escriben a la vez. */
        private val turno = Mutex()
    }
}
