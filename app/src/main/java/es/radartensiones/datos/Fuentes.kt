package es.radartensiones.datos

import java.io.InputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal fun json(texto: String) = try {
    Json.parseToJsonElement(texto)
} catch (_: IllegalArgumentException) {
    throw Anomalia("la respuesta no es JSON")
}

/** Un aviso de mantenimiento en HTML también puede leerse como un texto JSON suelto. */
internal fun objeto(texto: String) = json(texto) as? JsonObject ?: throw Anomalia("la respuesta no es la esperada")

internal fun JsonObject.texto(clave: String) = this[clave]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull ?: ""

/** Actividad en prensa por país y día. Son menciones codificadas por máquina, no hechos comprobados. */
object Gdelt {
    const val DIAS = 28
    private const val COLUMNAS = 58
    private const val CONFLICTO_MATERIAL = "4"

    class Dia(val filas: List<PrensaDia>, val sinAsignar: Map<String, Int>)

    fun url(d: LocalDate) = "https://data.gdeltproject.org/events/%04d%02d%02d.export.CSV.zip".format(d.year, d.monthValue, d.dayOfMonth)

    /** Días de la ventana que faltan, del más reciente al más antiguo. GDELT publica cada día al siguiente. */
    fun faltan(guardados: Collection<Int>, hoy: LocalDate): List<LocalDate> =
        (1L..DIAS).map(hoy::minusDays).filter { dia(it) !in guardados }

    suspend fun bajar(red: Red, paises: Paises, d: LocalDate): Dia = red.abrir(url(d)) { leer(it, paises, d) }

    fun leer(entrada: InputStream, paises: Paises, d: LocalDate): Dia {
        val total = HashMap<String, IntArray>()
        val raros = HashMap<String, Int>()
        var n = 0
        ZipInputStream(entrada).use { zip ->
            exigir(zip.nextEntry != null) { "GDELT no envió un ZIP" }
            zip.bufferedReader().forEachLine { linea ->
                n++
                val c = linea.split('\t')
                exigir(c.size == COLUMNAS) { "GDELT cambió de formato: ${c.size} columnas" }
                val pais = paises.porFips(c[51])
                if (pais != null) {
                    val t = total.getOrPut(pais.iso) { IntArray(2) }
                    t[0]++
                    if (c[29] == CONFLICTO_MATERIAL) t[1]++
                } else if (!paises.ignoraFips(c[51])) raros.merge(c[51], 1, Int::plus)
            }
        }
        exigir(n >= 15_000 && total.size >= 120) { "GDELT solo trae $n eventos de ${total.size} países" }
        exigir(raros.values.sum() < n / 100) { "GDELT usa códigos de país desconocidos: ${raros.keys}" }
        return Dia(total.map { (iso, t) -> PrensaDia(dia(d), iso, t[0], t[1]) }, raros)
    }
}

object OpenSanctions {
    const val URL = "https://data.opensanctions.org/datasets/latest/sanctions/targets.simple.csv"
    private val ENTIDADES = setOf("Organization", "Company", "LegalEntity", "PublicBody")

    class Lote(val filas: List<Sancionados>, val total: Int, val hasta: Int, val sinAsignar: Map<String, Int>)

    suspend fun bajar(red: Red, paises: Paises, totalPrevio: Int): Lote = red.abrir(URL) { leer(it, paises) }.also {
        exigir(it.total >= 40_000) { "OpenSanctions solo trae ${it.total} registros" }
        exigir(it.total > totalPrevio * 0.7) { "OpenSanctions ha pasado de $totalPrevio a ${it.total} registros" }
        exigir(it.sinAsignar.values.sum() < it.total / 100) { "OpenSanctions usa códigos desconocidos: ${it.sinAsignar.keys}" }
    }

    fun leer(entrada: InputStream, paises: Paises): Lote = Csv.leer(entrada) { csv ->
        val esquema = csv.columna("schema")
        val columna = csv.columna("countries")
        val visto = csv.columna("last_seen")
        val suma = HashMap<String, IntArray>()
        val raros = HashMap<String, Int>()
        var total = 0
        var hasta = ""
        for (f in csv.filas()) {
            total++
            if (f[visto] > hasta) hasta = f[visto]
            val i = when (f[esquema]) { "Person" -> 0; in ENTIDADES -> 1; else -> 2 }
            // Quien figura en dos países cuenta en ambos, pero solo una vez en cada uno.
            f[columna].split(';').mapNotNullTo(HashSet()) { c ->
                paises.porIso2(c)?.iso ?: null.also { if (!paises.ignoraIso2(c)) raros.merge(c, 1, Int::plus) }
            }.forEach { suma.getOrPut(it) { IntArray(3) }[i]++ }
        }
        exigir(total > 0) { "OpenSanctions llegó vacío" }
        Lote(suma.map { (iso, s) -> Sancionados(iso, s[0], s[1], s[2]) }, total, dia(hasta.take(10)), raros)
    }
}

/** Elecciones nacionales y referendos de los próximos 12 meses. */
object Elecciones {
    private val TIPOS = mapOf("Q858439" to "presidenciales", "Q1076105" to "legislativas", "Q1079032" to "generales", "Q43109" to "referéndum")

    fun consulta(desde: LocalDate) = """
        SELECT DISTINCT ?e ?eLabel ?iso ?fecha ?prec ?raiz ?jiso WHERE {
          hint:Query hint:optimizer "None" .
          ?v wikibase:timeValue ?fecha . hint:Prior hint:rangeSafe true .
          FILTER(?fecha >= "${desde}T00:00:00Z"^^xsd:dateTime && ?fecha < "${desde.plusMonths(1)}T00:00:00Z"^^xsd:dateTime)
          ?s psv:P585 ?v ; wikibase:rank ?rango . FILTER(?rango != wikibase:DeprecatedRank)
          ?e p:P585 ?s . ?v wikibase:timePrecision ?prec .
          ?e wdt:P17 ?p . ?p wdt:P298 ?iso .
          ?e wdt:P31 ?tipo . ?tipo wdt:P279* ?raiz .
          VALUES ?raiz { ${TIPOS.keys.joinToString(" ") { "wd:$it" }} }
          OPTIONAL { ?e wdt:P1001 ?j . ?j wdt:P298 ?jiso }
          SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
        }""".trimIndent()

    fun url(sparql: String) = "https://query.wikidata.org/sparql?query=" + codificar(sparql)

    class Fila(val id: String, val nombre: String, val iso: String, val fecha: LocalDate, val precision: Int, val raiz: String, val jurisdiccion: String)

    /** Por meses: una consulta más larga agota el tiempo de Wikidata. */
    fun meses(hoy: LocalDate): List<LocalDate> {
        val mes = hoy.withDayOfMonth(1)
        // Las fechas de "algún día de este año" están guardadas en el 1 de enero.
        return (listOf(hoy.withDayOfYear(1)) + (0L..12L).map(mes::plusMonths)).distinct()
    }

    suspend fun bajar(red: Red, paises: Paises, hoy: LocalDate): List<Eleccion> {
        val filas = meses(hoy).flatMap { m -> red.abrir(url(consulta(m)), "text/csv", ::leer) }
        return ordenar(filas, paises, hoy).also { exigir(it.size >= 15) { "Wikidata solo da ${it.size} elecciones" } }
    }

    fun leer(entrada: InputStream): List<Fila> = Csv.leer(entrada) { c ->
        val i = listOf("e", "eLabel", "iso", "fecha", "prec", "raiz", "jiso").map(c::columna)
        c.filas().map { f ->
            Fila(
                f[i[0]].substringAfterLast('/'), f[i[1]], f[i[2]], LocalDate.parse(f[i[3]].take(10)), f[i[4]].toInt(),
                f[i[5]].substringAfterLast('/'), f[i[6]],
            )
        }.toList()
    }

    fun ordenar(filas: List<Fila>, paises: Paises, hoy: LocalDate): List<Eleccion> {
        val limite = hoy.plusMonths(12)
        val todas = filas.filter { paises.porIso(it.iso) != null && esNacional(it) }.groupBy { it.id to it.iso }.values.mapNotNull { g ->
            val mejor = g.maxOf { it.precision }.coerceAtMost(11)
            // Una fecha pasada no hace dudosa la futura, pero si solo quedan pasadas ya se ha celebrado.
            val fechas = g.filter { it.precision == mejor }.map { it.fecha }.distinct().sorted().filter { final(it, mejor) >= hoy }
            val primera = fechas.firstOrNull() ?: return@mapNotNull null
            if (primera > limite) return@mapNotNull null
            val certeza = when { fechas.size > 1 -> "dudosa"; mejor == 11 -> "dia"; mejor == 10 -> "mes"; else -> "anio" }
            Eleccion("${g[0].id}-${g[0].iso}", g[0].iso, tipo(g), dia(primera), certeza, fechas.drop(1).joinToString(","))
        }
        // Wikidata tiene a veces varias fichas de la misma cita ("2027…" y "next…"): quedan las más precisas.
        return todas.groupBy { it.iso to if (it.tipo == "generales") "legislativas" else it.tipo }.values
            .flatMap { g -> g.minOf { ORDEN.indexOf(it.certeza) }.let { m -> g.filter { ORDEN.indexOf(it.certeza) == m || (m > 0 && it.certeza != "anio") }.distinctBy { it.fecha } } }
            .sortedWith(compareBy({ it.fecha }, { it.iso }))
    }

    private val ORDEN = listOf("dia", "dudosa", "mes", "anio")

    /** Las presidenciales siempre son nacionales. El resto solo entra si Wikidata dice que abarca el país. */
    private fun esNacional(f: Fila) = !f.nombre.contains("by-election", true) &&
        (f.jurisdiccion == f.iso || (f.jurisdiccion.isEmpty() && f.raiz == "Q858439" && !f.nombre.contains("primar", true)))

    private fun tipo(g: List<Fila>): String {
        val raices = g.mapTo(HashSet()) { it.raiz }
        return when {
            "Q1079032" in raices || g[0].nombre.contains("general election", true) -> "generales"
            else -> TIPOS.entries.first { it.key in raices }.value
        }
    }

    private fun final(f: LocalDate, precision: Int) = when (precision) {
        11 -> f
        10 -> f.withDayOfMonth(f.lengthOfMonth())
        // "En algún momento de 2026" deja de ser útil al acabar el año: lo normal es que ya se haya celebrado.
        else -> LocalDate.of(f.year, 9, 30)
    }
}

/** Tránsitos diarios por 28 pasos marítimos estratégicos. */
object PortWatch {
    const val DIAS = 400L // 13 meses: 12 para comparar con hace un año y uno de margen.
    private const val PAGINA = 10_000
    private const val BASE = "https://services9.arcgis.com/weJ1QsnbMYJlCHdG/arcgis/rest/services/Daily_Chokepoints_Data/FeatureServer/0/query"
    private const val CAMPOS = "date,portid,n_total,n_tanker,n_container,n_dry_bulk"

    fun url(desde: LocalDate, salto: Int) = BASE + "?f=json&returnGeometry=false&outFields=$CAMPOS&orderByFields=" + codificar("portid,date") +
        "&where=" + codificar("date >= DATE '$desde'") + "&resultRecordCount=$PAGINA&resultOffset=$salto"

    suspend fun bajar(red: Red, hoy: LocalDate, hastaPrevio: Int): List<PasoDia> {
        val filas = ArrayList<PasoDia>()
        do {
            val (pagina, quedan) = red.abrir(url(hoy.minusDays(DIAS + 10), filas.size)) { leer(it.readBytes().decodeToString()) }
            filas += pagina
        } while (quedan && pagina.isNotEmpty())
        val unicas = filas.distinctBy { it.paso to it.dia }
        val hasta = unicas.maxOfOrNull { it.dia } ?: throw Anomalia("PortWatch llegó vacío")
        val recorte = unicas.filter { it.dia > hasta - DIAS }
        val pasos = recorte.groupBy { it.paso }
        exigir(pasos.size >= 25 && recorte.size >= pasos.size * 350) { "PortWatch solo trae ${recorte.size} días de ${pasos.size} pasos" }
        exigir(hasta >= hastaPrevio) { "PortWatch ha retrocedido al ${fecha(hasta)}" }
        return recorte
    }

    fun leer(texto: String): Pair<List<PasoDia>, Boolean> {
        val o = objeto(texto)
        exigir("features" in o) { "PortWatch respondió con un error" }
        val filas = o.getValue("features").jsonArray.map { f ->
            val a = f.jsonObject.getValue("attributes").jsonObject
            fun n(k: String) = a.texto(k).toIntOrNull() ?: 0
            val total = n("n_total")
            PasoDia(a.texto("portid"), dia(a.texto("date").take(10)), total, n("n_tanker"), n("n_container"), n("n_dry_bulk"), total - n("n_tanker") - n("n_container") - n("n_dry_bulk"))
        }
        return filas to (o["exceededTransferLimit"]?.jsonPrimitive?.content == "true")
    }
}

/** Población, PIB e inflación (Banco Mundial); capital y forma de gobierno (Wikidata, sin las que ya terminaron: México fue un imperio). */
object Basicos {
    val INDICADORES = mapOf("poblacion" to "SP.POP.TOTL", "pib" to "NY.GDP.MKTP.CD", "inflacion" to "FP.CPI.TOTL.ZG")
    const val CONSULTA = """SELECT ?iso ?capitalLabel ?gobLabel ?art WHERE { ?p wdt:P298 ?iso . OPTIONAL { ?p wdt:P36 ?capital } OPTIONAL { ?p p:P122 ?s . ?s ps:P122 ?gob ; a wikibase:BestRank . FILTER NOT EXISTS { ?s pq:P582 ?fin } ?gob rdfs:label ?gobLabel . FILTER(LANG(?gobLabel) = "es") } OPTIONAL { ?art schema:about ?p ; schema:isPartOf <https://es.wikipedia.org/> } SERVICE wikibase:label { bd:serviceParam wikibase:language "es,en". } }"""
    private val SIN_NOMBRE = Regex("Q\\d+")

    class Lote(val indicadores: List<Indicador>, val textos: List<PaisTexto>)

    fun url(codigo: String) = "https://api.worldbank.org/v2/country/all/indicator/$codigo?format=json&mrnev=1&per_page=400"

    suspend fun bajar(red: Red, paises: Paises): Lote {
        val indicadores = INDICADORES.flatMap { (clave, codigo) ->
            leerBanco(red.texto(url(codigo)), clave, paises).also { exigir(it.size >= 150) { "el Banco Mundial solo da $clave de ${it.size} países" } }
        }
        val textos = red.abrir(Elecciones.url(CONSULTA), "text/csv") { leerPaises(it, paises) }
        exigir(textos.size >= 180) { "Wikidata solo describe ${textos.size} países" }
        return Lote(indicadores, textos)
    }

    fun leerBanco(texto: String, clave: String, paises: Paises): List<Indicador> {
        val datos = (json(texto) as? JsonArray)?.getOrNull(1) as? JsonArray ?: throw Anomalia("el Banco Mundial respondió con un error")
        return datos.map { it.jsonObject }.filter { it["value"] !is JsonNull && paises.porIso(it.texto("countryiso3code")) != null }
            .map { Indicador(it.texto("countryiso3code"), clave, it.getValue("date").jsonPrimitive.int, it.getValue("value").jsonPrimitive.double) }
    }

    fun leerPaises(entrada: InputStream, paises: Paises): List<PaisTexto> = Csv.leer(entrada) { c ->
        val (iso, capital, gobierno, articulo) = listOf("iso", "capitalLabel", "gobLabel", "art").map(c::columna)
        fun List<List<String>>.unir(i: Int) = map { it[i] }.filter { it.isNotBlank() && !SIN_NOMBRE.matches(it) }.distinct().sorted().joinToString(", ")
        c.filas().toList().groupBy { it[iso] }.filterKeys { paises.porIso(it) != null }
            .map { (k, g) -> PaisTexto(k, g.unir(capital), g.unir(gobierno), g.map { it[articulo] }.firstOrNull { it.isNotEmpty() } ?: "") }
    }
}

/** Resumen de Wikipedia y titulares: solo se piden al abrir la ficha de un país. */
object Ficha {
    /** Nombres que en inglés también son un estado o una persona: la noticia tiene que citar además otro lugar. */
    private val DUDOSOS = mapOf("GEO" to "Tbilisi", "JOR" to "Amman", "TCD" to "Africa")

    /** Ningún titular dice "People's Republic of China". */
    private val PRENSA = mapOf(
        "CHN" to "China", "USA" to "United States", "GBR" to "Britain", "COD" to "DR Congo", "COG" to "Republic of Congo",
        "BHS" to "Bahamas", "GMB" to "Gambia", "BIH" to "Bosnia", "TTO" to "Trinidad",
    )
    private fun enPrensa(p: Pais) = PRENSA[p.iso] ?: p.ingles

    /** Lugares que contienen el nombre de un país y no son ese país. Se suman los países de nombre más largo. */
    private val AJENOS = listOf("New Mexico", "Northern Ireland", "New Jersey", "Gulf of Mexico", "Gulf of Guinea", "New Britain", "Democratic Republic of Congo")

    /** El titular nombra al país como palabra entera: "Niger" no vale en "Nigeria", ni "Oman" en "woman". GDELT quita los apóstrofos: "Irans". */
    fun nombra(titulo: String, p: Pais, paises: Paises): Boolean {
        val nombre = enPrensa(p)
        val largos = (paises.lista.filter { it.iso != p.iso }.map { it.ingles } + AJENOS).filter { it.length > nombre.length && it.contains(nombre, true) }
        val limpio = largos.fold(titulo) { t, x -> t.replace(x, "", true) }
        return Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(nombre) + "s?(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).containsMatchIn(limpio)
    }

    fun urlResumen(articulo: String) = "https://es.wikipedia.org/api/rest_v1/page/summary/" + articulo.substringAfterLast("/wiki/")

    fun urlTitulares(p: Pais) = "https://api.gdeltproject.org/api/v2/context/context?mode=artlist&maxrecords=75&timespan=72h&format=json&query=" +
        codificar(listOfNotNull(enPrensa(p), DUDOSOS[p.iso]).joinToString(" ") { if (' ' in it) "\"$it\"" else it }) // GDELT rechaza "Iran" entre comillas por corto.

    fun leerResumen(texto: String, iso: String, ahora: Long): Resumen {
        val o = objeto(texto)
        exigir(o.texto("extract").isNotBlank()) { "Wikipedia no da resumen" }
        val url = o["content_urls"]?.jsonObject?.get("desktop")?.jsonObject?.texto("page") ?: ""
        return Resumen(iso, o.texto("extract"), url, ahora)
    }

    /** GDELT devuelve cualquier noticia que mencione el país: solo valen las que lo nombran en el titular. */
    fun leerTitulares(texto: String, p: Pais, paises: Paises): List<Titular> {
        val articulos = objeto(texto)["articles"]?.jsonArray ?: return emptyList()
        return articulos.map { it.jsonObject }.filter { nombra(it.texto("title"), p, paises) && it.texto("url").startsWith("http") }
            .distinctBy { a -> normal(a.texto("title")) }.distinctBy { it.texto("url") }
            .map { a ->
                val f = a.texto("seendate")
                Titular(p.iso, a.texto("url"), a.texto("title").trim(), a.texto("domain"), a.texto("language").lowercase(), dia("${f.take(4)}-${f.substring(4, 6)}-${f.substring(6, 8)}"))
            }.take(10)
    }

    /** El mismo teletipo se publica en muchos medios con el nombre del medio al final. */
    private fun normal(t: String) = t.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.trim().take(50)
}

fun diasEntre(a: LocalDate, b: LocalDate) = ChronoUnit.DAYS.between(a, b)
