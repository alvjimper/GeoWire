package es.radartensiones.calculo

import es.radartensiones.datos.CopiaUcdp
import es.radartensiones.datos.EventoUcdp
import es.radartensiones.datos.PaisUcdp
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FamiliasTest {
    private val hasta = LocalDate.of(2026, 11, 30)
    private val ventana = Ventana.de90Dias(hasta)
    private val paises = PaisUcdp.leer(File("src/main/assets/datos/paises_ucdp.json").readText())

    private fun evento(pais: Int, conflicto: Int, a: String, b: String, tipo: Int = 1) =
        EventoUcdp(0.0, 0.0, 10, 10, 10, hasta, hasta, 1, pais, tipo, conflicto, a, b)

    private fun agrupar(vararg e: EventoUcdp) = Familias.agrupar(e.toList(), ventana, paises)
    private fun List<Familia>.de(e: EventoUcdp) = single { e in it.eventos }.id

    @Test fun `compartir un gobierno relaciona dos conflictos`() {
        val a = evento(770, 1, "Government of Pakistan", "TTP")
        val b = evento(770, 2, "Government of Pakistan", "BRAS")
        val c = evento(625, 3, "Government of Sudan", "SFA")
        val f = agrupar(a, b, c)
        assertEquals(f.de(a), f.de(b))
        assertNotEquals(f.de(a), f.de(c))
    }

    @Test fun `los civiles y los actores sin identificar no relacionan`() {
        val a = evento(625, 1, "SFA", "Civilians", 3)
        val b = evento(100, 2, "ELN", "Civilians", 3)
        val c = evento(70, 3, "XXX70", "XXX70", 2)
        val f = agrupar(a, b, c)
        assertNotEquals(f.de(a), f.de(b))
        assertEquals(Familias.RESTO, f.de(c))
    }

    @Test fun `el Estado Islamico no une paises distintos`() {
        val a = evento(490, 1, "Government of DR Congo (Zaire)", "IS")
        val b = evento(770, 2, "Government of Pakistan", "IS")
        // Mismo identificador de conflicto en varios países, como hace UCDP con "IS - Civilians".
        val c = evento(490, 506, "IS", "Civilians", 3)
        val d = evento(770, 506, "IS", "Civilians", 3)
        val f = agrupar(a, b, c, d)
        assertEquals(f.de(a), f.de(c))
        assertEquals(f.de(b), f.de(d))
        assertNotEquals(f.de(a), f.de(b))
    }

    @Test fun `el mismo numero con otro tipo de violencia es otro conflicto`() {
        val a = evento(100, 35, "ELN", "Civilians", 1)
        val b = evento(100, 35, "Los Lobos", "Civilians", 2)
        val f = agrupar(a, b)
        assertNotEquals(f.de(a), f.de(b))
    }

    @Test fun `una coalicion enlaza solo con los gobiernos de la region`() {
        val iran = evento(630, 1, "Government of Iran", "Government of Israel, Government of United States of America")
        val gaza = evento(666, 2, "Government of Israel", "Hamas")
        val america = evento(2, 3, "Government of United States of America", "Otro")
        val f = agrupar(iran, gaza, america)
        assertEquals(f.de(iran), f.de(gaza))
        assertNotEquals(f.de(iran), f.de(america))
    }

    @Test fun `dos eventos con los mismos valores cuentan dos veces`() {
        val e = { evento(625, 3, "Government of Sudan", "SFA") }
        assertEquals(20, agrupar(e(), e()).first().muertes)
    }

    @Test fun `el color no depende del orden ni del tamano`() {
        val pakistan = evento(770, 1, "Government of Pakistan", "TTP")
        val sudan = evento(625, 3, "Government of Sudan", "SFA")
        val color = { f: List<Familia> -> f.single { sudan in it.eventos }.color }
        assertEquals("#62EAFD", color(agrupar(sudan, pakistan)))
        assertEquals("#62EAFD", color(agrupar(pakistan, evento(770, 1, "Government of Pakistan", "TTP"), sudan)))
    }

    @Test fun `con datos reales ningun color se repite y no se pierde ningun evento`() {
        val copia = CopiaUcdp.leer(File("src/main/assets/datos/ucdp.json").readText())
        val f = Familias.agrupar(copia.eventos, Ventana.de90Dias(copia.hasta), paises)
        f.forEach { println("FAMILIA ${it.id} ${it.color} ${it.nombre} | ${it.muertes} (${it.baja}-${it.alta}) | ${it.eventos.size} ev | ${it.actores}") }
        assertEquals(f.size, f.map { it.color }.distinct().size)
        assertEquals(13, f.size)
        assertEquals(Familias.RESTO, f.last().id)
        assertEquals(f.dropLast(1).map { it.muertes }.sortedDescending(), f.dropLast(1).map { it.muertes })
        assertEquals(copia.eventos.count { Ventana.de90Dias(copia.hasta).muertes(it) > 0 }, f.sumOf { it.eventos.size })
        f.forEach { assertTrue(it.baja <= it.muertes && it.muertes <= it.alta) }
    }
}
