package es.radartensiones.datos

import androidx.room3.useWriterConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Descarga de verdad todas las fuentes en el dispositivo. Solo con `-e real 1`. */
@RunWith(AndroidJUnit4::class)
class DescargaRealTest {
    @Test fun todasLasFuentes() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("real") == "1")
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        contexto.deleteDatabase("real.db")
        val base = Base.abrir(contexto, "real.db")
        try {
            val s = Sincronizador(base, Paises.leer(contexto.leerDatos("paises.json")))
            s.sembrar { contexto.leerDatos("semilla.json") }
            // Se olvida lo procesado para obligar a descargarlo todo; de GDELT, los dos últimos días.
            base.transaccion { estados().forEach { ponerEstado(it.copy(version = "")) } }
            base.useWriterConnection { c -> c.usePrepared("DELETE FROM PrensaDia WHERE dia > (SELECT MAX(dia) FROM PrensaDia) - 2") { it.step() } }
            val antes = base.datos().run { eventos().size to serie().size }
            val fallidas = Fuente.entries.flatMap { f ->
                val t = System.nanoTime()
                s.actualizar(listOf(f), forzar = true).also { println("RADAR REAL $f ${(System.nanoTime() - t) / 1_000_000} ms ${base.datos().estados().first { it.fuente == f.name }.let { "hasta ${fecha(it.hasta)} ${it.error} ${it.aviso}" }}") }
            }
            println("RADAR REAL ficha ${s.abrirFicha("SDN")}: ${base.datos().resumen("SDN")?.texto?.take(60)} | ${base.datos().titulares("SDN").map { it.titulo }}")
            println("RADAR REAL ${base.datos().eventos().size} eventos, hoy ${LocalDate.now()}")
            repeat(2) {
                val t = System.nanoTime()
                val mal = Noticias.actualizar(base, Paises.leer(contexto.leerDatos("paises.json")))
                println("RADAR REAL noticias ${(System.nanoTime() - t) / 1_000_000} ms, fallan $mal, ${base.datos().noticias().groupingBy { it.canal }.eachCount()}")
            }
            assertEquals(emptyList<Fuente>(), fallidas)
            assertEquals(28, base.datos().diasPrensa().size)
            // Con los mismos archivos que la copia inicial, el móvil llega al mismo resultado.
            if (base.datos().estados().first { it.fuente == "UCDP" }.hasta == dia("2026-11-30")) assertEquals(antes, base.datos().run { eventos().size to serie().size })
        } finally { base.close(); contexto.deleteDatabase("real.db") }
    }
}
