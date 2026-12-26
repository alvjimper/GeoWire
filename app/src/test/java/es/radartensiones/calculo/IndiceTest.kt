package es.radartensiones.calculo

import es.radartensiones.busqueda.buscar
import es.radartensiones.busqueda.plano
import es.radartensiones.datos.Evento
import es.radartensiones.datos.PasoDia
import es.radartensiones.datos.PrensaDia
import es.radartensiones.datos.Real
import java.io.File
import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IndiceTest {
    private val hoy = LocalDate.of(2026, 12, 26)
    private val regimenes = Json { ignoreUnknownKeys = true }.decodeFromString<List<Regimen>>(File("src/main/assets/datos/regimenes.json").readText())
    private val reales by lazy { Tensiones.calcular(Real.paises.lista, Real.semilla.eventos, Real.hasta, Real.semilla.prensa, sancionados(regimenes, hoy)) }
    private fun real(iso: String) = reales.first { it.pais.iso == iso }
    private fun muertes(ahora: Double, antes: Double) = Muertes(ahora, ahora, ahora, antes)
    private val normal = SenalPrensa(0.15, 0.15, 0.13)

    /** Lista para revisar a mano: sale en la consola de los tests. */
    @Test fun `los 25 primeros`() {
        val o = reales.filter { it.indice != null }.sortedByDescending { it.indice!!.total }
        o.take(25).forEachIndexed { i, t ->
            println(t.run { "INDICE ${i + 1} ${pais.nombre} ${indice!!.total} ${indice.tramo} ${indice.puntos.values} muertes ${muertes!!.ahora.toInt()} antes ${muertes.antes.toInt()} prensa ${prensa?.let { "%.3f/%.3f".format(it.semana, it.habitual) }}${if (indice.parcial) " PARCIAL" else ""}" })
        }
        println("INDICE tramos ${o.groupingBy { it.indice!!.tramo }.eachCount()}, parciales ${o.count { it.indice!!.parcial }}, sin muertes: ${o.filter { it.muertes!!.ahora < 1 }.take(6).map { "${it.pais.nombre} ${it.indice!!.total}" }}")
        println("INDICE cambios ${Tensiones.cambios(reales, 8).map { "${it.pais.nombre} ${it.muertes!!.antes.toInt()}→${it.muertes.ahora.toInt()}" }}")
    }

    @Test fun `los pesos suman cien`() = assertEquals(100, Componente.entries.sumOf { it.peso })

    @Test fun `cero muertes es calma y sin cobertura no hay indice`() {
        assertEquals(0, Tensiones.indice(muertes(0.0, 0.0), normal, false)!!.total)
        assertNull(Tensiones.indice(null, normal, true))
        assertNotNull(real("ESP").muertes)
        assertEquals("calma", real("ESP").indice!!.tramo)
        assertNull(real("VAT").indice)
    }

    @Test fun `sin prensa el indice es parcial y reparte su peso`() {
        val i = Tensiones.indice(muertes(1000.0, 1000.0), null, true)!!
        assertTrue(i.parcial)
        assertNull(i.puntos[Componente.PRENSA])
        assertEquals(13, i.puntos[Componente.SANCIONES])
        assertFalse(Tensiones.indice(muertes(1000.0, 1000.0), normal, true)!!.parcial)
    }

    @Test fun `de 1 a 3 muertes no cuenta como cambio y mejorar no suma`() {
        assertEquals(0, Tensiones.indice(muertes(3.0, 1.0), normal, false)!!.puntos[Componente.CAMBIO])
        assertEquals(0, Tensiones.indice(muertes(300.0, 900.0), normal, false)!!.puntos[Componente.CAMBIO])
        assertTrue(Tensiones.indice(muertes(300.0, 100.0), normal, false)!!.puntos[Componente.CAMBIO]!! > 0)
    }

    @Test fun `la prensa necesita un minimo y solo suma si sube`() {
        fun dias(n: Int, reciente: Int, antes: Int) = (1..28).map { PrensaDia(it, "AAA", n, if (it > 21) reciente else antes) }
        assertNull(Tensiones.senal(dias(10, 5, 1), 28, 0.13))
        assertEquals(0.0, Tensiones.senal(dias(100, 5, 20), 28, 0.13)!!.fuerza, 0.0)
        assertTrue(Tensiones.senal(dias(100, 30, 10), 28, 0.13)!!.fuerza > 0.5)
        // Sin datos de la última semana no hay señal, aunque la ventana tenga muchos.
        assertNull(Tensiones.senal(dias(100, 5, 5), 40, 0.13))
    }

    @Test fun `solo las sanciones contra el pais suman`() {
        val personas = sancionados(regimenes, hoy).filter { it.trama == Trama.PERSONAS }.map { it.iso }
        assertTrue(personas.isNotEmpty())
        for (iso in personas) assertFalse(iso, real(iso).regimen)
    }

    @Test fun `los puntos suman el total en todos los paises`() {
        for (t in reales) t.indice?.let { i -> assertEquals(t.pais.iso, i.total, minOf(100, i.puntos.values.sumOf { it ?: 0 })) }
    }

    @Test fun `Gaza y Cisjordania cuentan en Palestina`() {
        assertEquals(6660, Real.paises.gwPorLugar(666, "Gaza Strip", 31.5, 34.45))
        assertEquals(6660, Real.paises.gwPorLugar(666, "", 32.22, 35.25))
        assertEquals(666, Real.paises.gwPorLugar(666, "", 32.08, 34.78))
        assertEquals(651, Real.paises.gwPorLugar(651, "", 31.5, 34.45))
        // El Aaiún y Tifariti, a ambos lados del muro; Tarfaya y Rabat son Marruecos.
        assertEquals(6000, Real.paises.gwPorLugar(600, "", 27.15, -13.2)); assertEquals(6000, Real.paises.gwPorLugar(600, "", 26.16, -10.57))
        assertEquals(600, Real.paises.gwPorLugar(600, "", 27.9, -12.9)); assertEquals(600, Real.paises.gwPorLugar(600, "", 34.02, -6.83))
        assertEquals("ESH", Real.paises.porGw(6000)?.iso)
        // Taybeh, en Israel: el contorno aproximado la dejaba dentro de Cisjordania.
        assertEquals(666, Real.paises.gwPorLugar(666, "Central district", 32.2667, 35.0103))
        assertTrue(real("PSE").muertes!!.ahora > real("ISR").muertes!!.ahora)
    }

    @Test fun `el rango contiene la mejor estimacion`() {
        for (t in reales) t.muertes?.let { assertTrue(t.pais.iso, it.baja <= it.ahora + 1e-6 && it.ahora <= it.alta + 1e-6) }
    }

    @Test fun `cambios ignora cifras minimas`() {
        val t = Tensiones.cambios(reales, 100)
        assertTrue(t.isNotEmpty() && t.all { maxOf(it.muertes!!.ahora, it.muertes.antes) >= ConfigIndice.CAMBIO_MINIMO })
    }

    @Test fun `comparacion de un paso con hace un anio`() {
        val filas = (1..400).map { PasoDia("p", it, if (it > 366) 10 else 20, 1, 2, 3, 4) }
        val (ahora, antes) = comparar(filas, 28)
        assertEquals(28, ahora.size)
        assertEquals(10.0, ahora.last(), 0.0)
        assertEquals(20.0, antes.last(), 0.0)
        assertEquals(TipoBarco.OTROS, porTipo(filas).first().first)
        // Con un hueco reciente la línea se corta antes, no se inventa.
        assertTrue(comparar(filas.filter { it.dia != 390 }, 28).first.size < 28)
    }

    @Test fun `el buscador ignora tildes y ordena`() {
        val n = Real.paises.lista
        fun q(t: String) = buscar(t, n) { listOf(it.nombre) }.map { it.iso }
        assertEquals("IRN", q("iran").first())
        assertEquals("SDN", q("SUDÁN").first())
        assertTrue("SSD" in q("sudan"))
        assertTrue(q("zzzz").isEmpty())
        assertEquals("ee uu", plano("EE. UU."))
    }

    @Test fun `los paises de cada paso existen`() {
        val pasos = Json { ignoreUnknownKeys = true }.decodeFromString<List<Paso>>(File("src/main/assets/datos/pasos.json").readText())
        assertEquals(28, pasos.size)
        for (p in pasos) { assertTrue(p.id, p.paises.isNotEmpty()); p.paises.forEach { assertNotNull(it, Real.paises.porIso(it)) } }
    }

    @Test fun `un pais cabe en el hueco de la ficha`() {
        val (lat, lon, zoom) = encajar(listOf(-9.24, 36.03, 3.31, 43.76), 427f, 366f, 110f)
        assertEquals(40.0, lat, 0.3)
        assertEquals(-2.97, lon, 0.05)
        assertTrue("$zoom", zoom in 4.0..5.0)
        // Groenlandia: el borde superior del mundo queda por encima de la pantalla.
        assertTrue(encajar(listOf(-73.0, 60.0, -12.0, 83.5), 427f, 366f, 110f).third > 1.7)
    }
}
