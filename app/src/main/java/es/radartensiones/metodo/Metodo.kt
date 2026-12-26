package es.radartensiones.metodo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.radartensiones.R
import es.radartensiones.calculo.ConfigIndice
import es.radartensiones.datos.Base
import es.radartensiones.datos.Canal
import es.radartensiones.datos.Descarga
import es.radartensiones.datos.Fuente
import es.radartensiones.datos.Situacion
import es.radartensiones.datos.situacion
import es.radartensiones.ficha.Enlace
import es.radartensiones.ficha.LARGA
import es.radartensiones.ficha.Principal
import es.radartensiones.ficha.Seccion
import es.radartensiones.ficha.Secundario
import es.radartensiones.ficha.momento
import es.radartensiones.mapa.Contenido
import es.radartensiones.tema.Aspecto
import es.radartensiones.tema.Letra
import es.radartensiones.tema.Tinta
import java.time.Instant
import java.time.ZoneId

private class Ficha(val nombre: Int, val licencia: Int, val url: String)

private val FUENTES = mapOf(
    Fuente.UCDP to Ficha(R.string.f_ucdp, R.string.l_ucdp, "https://ucdp.uu.se/downloads/"),
    Fuente.GDELT to Ficha(R.string.f_gdelt, R.string.l_gdelt, "https://www.gdeltproject.org/about.html"),
    Fuente.OPENSANCTIONS to Ficha(R.string.f_opensanctions, R.string.l_opensanctions, "https://www.opensanctions.org/licensing/"),
    Fuente.ELECCIONES to Ficha(R.string.f_elecciones, R.string.l_wikidata, "https://www.wikidata.org/wiki/Wikidata:Licensing"),
    Fuente.PORTWATCH to Ficha(R.string.f_portwatch, R.string.l_portwatch, "https://portwatch.imf.org/"),
    Fuente.BASICOS to Ficha(R.string.f_basicos, R.string.l_basicos, "https://datacatalog.worldbank.org/public-licenses"),
)

/** Las que van dentro de la app o se piden al abrir una ficha. */
private val OTRAS = listOf(
    Ficha(R.string.f_sanciones, R.string.l_sanciones, "https://www.sanctionsmap.eu/"),
    Ficha(R.string.f_wikipedia, R.string.l_wikipedia, "https://es.wikipedia.org/wiki/Wikipedia:Derechos_de_autor"),
    Ficha(R.string.f_mapa, R.string.l_mapa, "https://www.naturalearthdata.com/about/terms-of-use/"),
)

@Composable
fun Metodo(k: Contenido, alCerrar: () -> Unit) = Column(
    Modifier.fillMaxSize().background(Tinta.MarProfundo).clickable(interactionSource = null, indication = null) {}.safeDrawingPadding(),
) {
    Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.metodo), Modifier.weight(1f).semantics { heading() }, Tinta.Papel, style = Letra.titulo)
        Secundario(stringResource(R.string.cerrar), Modifier.clickable(role = Role.Button, onClick = alCerrar).padding(horizontal = 12.dp, vertical = 15.dp))
    }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        Seccion(stringResource(R.string.m_estado)) {
            Actualizar()
            for (f in Fuente.entries) EstadoDe(f, k)
        }
        Seccion(stringResource(R.string.m_noticias)) {
            Principal(stringResource(R.string.m_noticias_que), Modifier.padding(bottom = 6.dp))
            val contexto = LocalContext.current.applicationContext
            val canales by remember { Base.de(contexto).datos().observarCanales() }.collectAsState(emptyList())
            for (c in Canal.entries) {
                val e = canales.firstOrNull { it.canal == c.name }
                when {
                    e != null && e.exito == 0L -> Principal(stringResource(R.string.canal_falla_siempre, c.medio))
                    e == null -> Secundario(stringResource(R.string.canal_nunca, c.medio))
                    e.fallos >= 2 -> Principal(stringResource(R.string.canal_falla, c.medio, momento(e.exito, k.hoy)))
                    else -> Secundario(stringResource(R.string.canal_ok, c.medio, momento(e.exito, k.hoy)))
                }
            }
            Secundario(stringResource(R.string.m_noticias_licencia))
        }
        Seccion(stringResource(R.string.m_otras)) {
            OTRAS.forEach { o -> Column { Principal(stringResource(o.nombre)); Secundario(stringResource(o.licencia)); Enlace(stringResource(R.string.ver_condiciones), o.url) } }
        }
        Seccion(stringResource(R.string.m_indice)) {
            Principal(stringResource(R.string.m_indice_que), Modifier.padding(bottom = 6.dp))
            Principal(stringResource(R.string.m_violencia, ConfigIndice.PESO_VIOLENCIA), Modifier.padding(bottom = 6.dp))
            Principal(stringResource(R.string.m_cambio, ConfigIndice.PESO_CAMBIO, ConfigIndice.CAMBIO_MINIMO.toInt()), Modifier.padding(bottom = 6.dp))
            Principal(stringResource(R.string.m_prensa, ConfigIndice.PESO_PRENSA), Modifier.padding(bottom = 6.dp))
            Principal(stringResource(R.string.m_sanciones, ConfigIndice.PESO_SANCIONES), Modifier.padding(bottom = 6.dp))
            Principal(stringResource(R.string.m_parcial), Modifier.padding(bottom = 6.dp))
            val t = ConfigIndice.TRAMOS
            Secundario(t.indices.joinToString(" · ") { i -> "${t[i].first}-${t.getOrNull(i + 1)?.first?.minus(1) ?: 100} ${t[i].second}" })
        }
        Seccion(stringResource(R.string.m_fronteras)) { Principal(stringResource(R.string.m_fronteras_texto)) }
        Seccion(stringResource(R.string.m_limites)) {
            for (t in listOf(R.string.m_limite_ucdp, R.string.m_limite_prensa, R.string.m_limite_elecciones, R.string.m_limite_mar, R.string.m_limite_sanciones)) Principal(stringResource(t), Modifier.padding(bottom = 6.dp))
        }
        Seccion(stringResource(R.string.m_aspecto)) { ElegirAspecto() }
        Seccion(stringResource(R.string.m_app)) {
            Principal(stringResource(R.string.m_privacidad))
            Secundario(stringResource(R.string.m_programas))
        }
    }
}

@Composable
private fun EstadoDe(f: Fuente, k: Contenido) {
    val ficha = FUENTES.getValue(f)
    val e = k.estados.getValue(f.name)
    val comprobado = LARGA.format(Instant.ofEpochMilli(e.exito).atZone(ZoneId.systemDefault()))
    Column {
        Principal(stringResource(ficha.nombre))
        when (e.situacion(k.hoy)) {
            Situacion.OK -> Secundario(stringResource(R.string.estado_ok, LARGA.format(k.hasta(f)), comprobado))
            Situacion.ATRASADA -> Principal(stringResource(R.string.estado_atrasada, LARGA.format(k.hasta(f)), comprobado))
            Situacion.CAIDA -> Principal(stringResource(R.string.estado_caida, LARGA.format(k.hasta(f)), comprobado))
        }
        Secundario(stringResource(ficha.licencia))
        Enlace(stringResource(R.string.ver_condiciones), ficha.url)
    }
}

@Composable
private fun Actualizar() {
    val contexto = LocalContext.current.applicationContext
    val marcha by remember { Descarga.marcha(contexto) }.collectAsState(Descarga.Companion.Marcha.QUIETA)
    var pedido by remember { mutableStateOf(false) }
    Text(
        stringResource(R.string.actualizar),
        Modifier.clip(RoundedCornerShape(12.dp)).background(Tinta.Tierra).clickable(role = Role.Button) { pedido = true; Descarga.ahora(contexto) }
            .heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 18.dp, vertical = 12.dp),
        Tinta.Papel, style = Letra.lectura,
    )
    if (pedido) Secundario(
        stringResource(
            when (marcha) {
                Descarga.Companion.Marcha.BAJANDO -> R.string.actualizando
                Descarga.Companion.Marcha.ESPERA_RED -> R.string.actualizar_red
                Descarga.Companion.Marcha.ESPERA_WIFI -> R.string.actualizar_wifi
                Descarga.Companion.Marcha.QUIETA -> R.string.actualizado
            },
        ),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun ElegirAspecto() {
    val contexto = LocalContext.current.applicationContext
    val elegido = Aspecto.elegido(contexto)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (a in Aspecto.entries) Text(
            stringResource(when (a) { Aspecto.SISTEMA -> R.string.aspecto_sistema; Aspecto.NOCHE -> R.string.aspecto_noche; Aspecto.DIA -> R.string.aspecto_dia }),
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (a == elegido) Tinta.Tierra else Color.Transparent)
                .selectable(a == elegido, role = Role.RadioButton) { a.aplicar(contexto) }.heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 8.dp, vertical = 12.dp),
            if (a == elegido) Tinta.Papel else Tinta.Bruma, textAlign = TextAlign.Center, style = Letra.etiqueta,
        )
    }
}
