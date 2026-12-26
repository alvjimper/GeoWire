package es.radartensiones.ficha

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import es.radartensiones.R
import es.radartensiones.tema.Noche
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Partes de la pantalla que ocupa el panel: resumen, lista y completo. */
private val ALTURAS = listOf(0.28f, 0.5f, 0.945f)
const val ALTURA_FICHA = 0.5f
val ALTURA_RESUMEN = ALTURAS.first()

/** Panel arrastrable en tres alturas. Al cambiar de [clave] vuelve a la altura [inicial] y arriba del todo. */
@Composable
fun Hoja(clave: Any, inicial: Float, altoPantalla: Dp, modifier: Modifier, cabecera: @Composable () -> Unit, cuerpo: @Composable () -> Unit) {
    val total = with(LocalDensity.current) { altoPantalla.toPx() }
    val parte = remember { Animatable(inicial) }
    val ambito = rememberCoroutineScope()

    fun mover(dy: Float) = ambito.launch { parte.snapTo((parte.value - dy / total).coerceIn(ALTURAS.first(), ALTURAS.last())) }
    fun ajustar(velocidad: Float) = ambito.launch {
        // Un gesto rápido pasa a la altura siguiente; uno lento se queda en la más cercana.
        val destino = when {
            velocidad < -800 -> ALTURAS.firstOrNull { it > parte.value + 0.01f } ?: ALTURAS.last()
            velocidad > 800 -> ALTURAS.lastOrNull { it < parte.value - 0.01f } ?: ALTURAS.first()
            else -> ALTURAS.minBy { abs(it - parte.value) }
        }
        parte.animateTo(destino, tween(220))
    }
    LaunchedEffect(clave) { parte.animateTo(inicial, tween(220)) }

    val desliza = remember(total) {
        object : NestedScrollConnection {
            private var movido = false
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0 || parte.value >= ALTURAS.last() - 0.001f || source != NestedScrollSource.UserInput) return Offset.Zero
                movido = true; mover(available.y); return Offset(0f, available.y)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
                movido = true; mover(available.y); return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!movido) return Velocity.Zero
                movido = false; ajustar(available.y); return available
            }
        }
    }
    Column(
        modifier.fillMaxWidth().height(altoPantalla * parte.value)
            .background(Noche.MarProfundo, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).nestedScroll(desliza),
    ) {
        Column(
            Modifier.fillMaxWidth().draggable(rememberDraggableState { mover(it) }, Orientation.Vertical, onDragStopped = { ajustar(it) }),
        ) {
            // TalkBack no arrastra: el asa también se pulsa.
            Box(
                Modifier.align(Alignment.CenterHorizontally).clickable(onClickLabel = stringResource(R.string.cambiar_altura), role = Role.Button) {
                    ambito.launch { parte.animateTo(if (parte.value > 0.9f) inicial else ALTURAS.last(), tween(220)) }
                }.padding(horizontal = 40.dp, vertical = 10.dp),
            ) { Box(Modifier.size(36.dp, 4.dp).background(Noche.Costa, RoundedCornerShape(2.dp))) }
            cabecera()
        }
        key(clave) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) { cuerpo() }
        }
    }
}
