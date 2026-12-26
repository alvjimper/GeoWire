package es.radartensiones.datos

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

fun Context.leerDatos(archivo: String): String = assets.open("datos/$archivo").bufferedReader().use { it.readText() }

fun sincronizador(contexto: Context) = Sincronizador(Base.de(contexto), Paises.leer(contexto.leerDatos("paises.json")))

suspend fun actualizarNoticias(contexto: Context, minimo: Long = 0) =
    Noticias.actualizar(Base.de(contexto), Paises.leer(contexto.leerDatos("paises.json")), minimo = minimo)

/** Noticias. Android agrupa y retrasa la tarea con el móvil quieto; no se fuerza porque gastaría batería. Lo que falle espera a la hora siguiente. */
class CadaHora(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {
    override suspend fun doWork(): Result { actualizarNoticias(applicationContext); return Result.success() }
}

/** Descarga diaria en segundo plano. Las fuentes grandes esperan a una red sin límite de datos. */
class Descarga(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {
    override suspend fun doWork(): Result {
        val wifi = inputData.getBoolean(WIFI, false)
        val s = sincronizador(applicationContext)
        s.sembrar { applicationContext.leerDatos("semilla.json") }
        val manual = inputData.getBoolean(MANUAL, false)
        if (manual && !wifi) actualizarNoticias(applicationContext, MINUTO)
        // A mano se pregunta a todas, aunque se comprobaran hoy. Menos a OpenSanctions, que son 86 MB y cambia poco.
        val (siempre, siToca) = Fuente.entries.filter { it.soloWifi == wifi }.partition { manual && it != Fuente.OPENSANCTIONS }
        val fallidas = s.actualizar(siempre, forzar = true) + s.actualizar(siToca)
        return if (fallidas.isNotEmpty() && runAttemptCount < 2 && !manual) Result.retry() else Result.success()
    }

    companion object {
        private const val WIFI = "wifi"
        private const val MANUAL = "manual"
        private const val MINUTO = 60_000L

        /** Lo que hace la petición manual. Con [ESPERA_WIFI] lo ligero ya ha terminado. */
        enum class Marcha { QUIETA, BAJANDO, ESPERA_RED, ESPERA_WIFI }

        /** A petición del usuario. Las fuentes grandes siguen esperando al Wi-Fi. */
        fun ahora(contexto: Context) {
            for (wifi in listOf(false, true)) {
                val red = Constraints.Builder().setRequiredNetworkType(if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build()
                val tarea = OneTimeWorkRequestBuilder<Descarga>().setConstraints(red).setInputData(workDataOf(WIFI to wifi, MANUAL to true)).build()
                WorkManager.getInstance(contexto).enqueueUniqueWork(if (wifi) "ahora-wifi" else "ahora", ExistingWorkPolicy.KEEP, tarea)
            }
        }

        fun marcha(contexto: Context): Flow<Marcha> = WorkManager.getInstance(contexto).run {
            combine(getWorkInfosForUniqueWorkFlow("ahora"), getWorkInfosForUniqueWorkFlow("ahora-wifi")) { ligera, grande ->
                fun List<WorkInfo>.en(e: WorkInfo.State) = any { it.state == e }
                when {
                    ligera.en(WorkInfo.State.RUNNING) || grande.en(WorkInfo.State.RUNNING) -> Marcha.BAJANDO
                    ligera.en(WorkInfo.State.ENQUEUED) -> Marcha.ESPERA_RED
                    grande.en(WorkInfo.State.ENQUEUED) -> Marcha.ESPERA_WIFI
                    else -> Marcha.QUIETA
                }
            }
        }

        fun programar(contexto: Context) {
            val conRed = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()
            WorkManager.getInstance(contexto).enqueueUniquePeriodicWork(
                "noticias", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<CadaHora>(1, TimeUnit.HOURS).setConstraints(conRed).build(),
            )
            for (wifi in listOf(false, true)) {
                val red = Constraints.Builder().setRequiredNetworkType(if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true).build()
                val tarea = PeriodicWorkRequestBuilder<Descarga>(1, TimeUnit.DAYS).setConstraints(red)
                    .setInputData(workDataOf(WIFI to wifi)).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES).build()
                WorkManager.getInstance(contexto).enqueueUniquePeriodicWork(if (wifi) "descarga-wifi" else "descarga", ExistingPeriodicWorkPolicy.KEEP, tarea)
            }
        }
    }
}
