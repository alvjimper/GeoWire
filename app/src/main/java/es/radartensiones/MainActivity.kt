package es.radartensiones

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import es.radartensiones.datos.Descarga
import es.radartensiones.mapa.Ajustes
import es.radartensiones.mapa.PantallaMapa
import es.radartensiones.tema.Tinta

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tinta.dia = !resources.configuration.isNightModeActive
        val barras = if (Tinta.dia) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(
            statusBarStyle = barras,
            navigationBarStyle = barras,
        )
        Descarga.programar(this)
        val ajustes = Ajustes.de(intent)
        if (ajustes.medir) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // solo en pruebas
        setContent { PantallaMapa(ajustes) }
    }
}
