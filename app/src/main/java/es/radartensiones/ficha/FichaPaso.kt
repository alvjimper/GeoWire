package es.radartensiones.ficha

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import es.radartensiones.R
import es.radartensiones.calculo.TipoBarco
import es.radartensiones.calculo.comparar
import es.radartensiones.calculo.mediaMovil
import es.radartensiones.calculo.porTipo
import es.radartensiones.datos.Fuente
import es.radartensiones.datos.fecha
import es.radartensiones.mapa.Contenido
import es.radartensiones.mapa.PasoConTrafico
import es.radartensiones.mapa.Seleccion
import es.radartensiones.tema.Noche

@Composable
fun FichaPaso(p: PasoConTrafico, k: Contenido, alElegir: (Seleccion) -> Unit) {
    val filas = k.transitos[p.paso.id].orEmpty()
    val t = p.trafico
    if (t == null || filas.isEmpty()) {
        Principal(stringResource(R.string.sin_datos))
    } else {
        Seccion(stringResource(R.string.paso_frente)) {
            Principal(stringResource(R.string.paso_semana, barcos(t.semana), barcos(t.semanaAntes)) + (t.cambio?.let { " (${porcentaje(it)})." } ?: "."))
            Principal(stringResource(R.string.paso_mes, barcos(t.mes), barcos(t.habitual)))
            val (ahora, antes) = remember(filas) { comparar(filas, 28) }
            if (ahora.size > 1) {
                val hasta = t.hasta.toEpochDay().toInt()
                Barograma(
                    ahora, Noche.Rutas, CORTA.format(fecha(hasta - ahora.lastIndex)), CORTA.format(t.hasta),
                    stringResource(R.string.paso_voz, barcos(t.semana), barcos(t.semanaAntes)),
                    { i -> stringResource(R.string.paso_lectura, CORTA.format(fecha(hasta - ahora.lastIndex + i)), barcos(ahora[i]), barcos(antes[i])) },
                    antes = antes,
                )
                Secundario(stringResource(R.string.paso_lineas))
            }
        }
        Seccion(stringResource(R.string.paso_anio)) {
            val serie = remember(filas) { mediaMovil(filas) }
            Barograma(
                serie.map { it.second }, Noche.Rutas, LARGA.format(fecha(serie.first().first)), LARGA.format(fecha(serie.last().first)),
                stringResource(R.string.paso_anio), { i -> stringResource(R.string.paso_dia, LARGA.format(fecha(serie[i].first)), barcos(serie[i].second)) },
            )
        }
        Seccion(stringResource(R.string.paso_tipos)) {
            for ((tipo, ahora, antes) in remember(filas) { porTipo(filas) }) Dato(
                stringResource(
                    when (tipo) {
                        TipoBarco.PETROLEROS -> R.string.petroleros
                        TipoBarco.CONTENEDORES -> R.string.contenedores
                        TipoBarco.GRANELEROS -> R.string.graneleros
                        TipoBarco.OTROS -> R.string.otros_barcos
                    },
                ),
                stringResource(R.string.barcos_dia, barcos(ahora)), stringResource(R.string.hace_un_anio, barcos(antes)),
            )
            Secundario(stringResource(R.string.paso_tipos_nota))
        }
    }
    val vecinos = p.paso.paises.mapNotNull { k.tensiones[it] }
    if (vecinos.isNotEmpty()) Seccion(stringResource(R.string.paso_paises)) {
        vecinos.forEach { v -> FilaPais(v, k) { alElegir(Seleccion(null, v.pais.iso)) } }
    }
    Secundario(stringResource(R.string.rutas_limites))
    Secundario(stringResource(R.string.fuente_rutas, LARGA.format(k.hasta(Fuente.PORTWATCH))) + k.aviso(Fuente.PORTWATCH))
}
