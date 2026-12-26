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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        Descarga.programar(this)
        val ajustes = Ajustes.de(intent)
        if (intent.hasExtra("motor")) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // solo en pruebas
        setContent { PantallaMapa(ajustes) }
    }
}
