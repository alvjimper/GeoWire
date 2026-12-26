package es.radartensiones.tema

import android.app.UiModeManager
import android.content.Context
import androidx.core.content.edit

/** El sistema recuerda el modo de cada app y recrea la pantalla; aquí solo se guarda cuál se eligió para enseñarlo. */
enum class Aspecto(val modo: Int) {
    SISTEMA(UiModeManager.MODE_NIGHT_AUTO), NOCHE(UiModeManager.MODE_NIGHT_YES), DIA(UiModeManager.MODE_NIGHT_NO);

    fun aplicar(contexto: Context) {
        ajustes(contexto).edit { putString(CLAVE, name) }
        contexto.getSystemService(UiModeManager::class.java).setApplicationNightMode(modo)
    }

    companion object {
        private const val CLAVE = "aspecto"
        private fun ajustes(c: Context) = c.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
        fun elegido(c: Context) = entries.firstOrNull { it.name == ajustes(c).getString(CLAVE, null) } ?: SISTEMA
    }
}
