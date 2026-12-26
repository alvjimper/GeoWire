package es.radartensiones.tema

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import es.radartensiones.calculo.Familias
import org.junit.Assert.assertTrue
import org.junit.Test

class ColoresTest {
    private fun contraste(a: Color, b: Color): Float {
        val (x, y) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (x + 0.05f) / (y + 0.05f)
    }

    private fun color(hex: String) = Color(0xFF000000 or hex.drop(1).toLong(16))

    @Test
    fun losTextosCumplenAA() {
        for (p in listOf(NOCHE, DIA)) for (tinta in listOf(p.papel, p.bruma)) for (fondo in listOf(p.marProfundo, p.tierra))
            assertTrue("${tinta.hex()} sobre ${fondo.hex()}", contraste(tinta, fondo) >= 4.5f)
    }

    @Test
    fun todasLasFamiliasSeVenDeDia() {
        val usados = Familias.COLORES.values + Familias.GRIS
        for (noche in usados) {
            val dia = color(FAMILIAS_DIA.getValue(noche))
            for (fondo in listOf(DIA.marProfundo, DIA.tierra)) assertTrue(noche, contraste(dia, fondo) >= 3f)
        }
    }
}
