package es.radartensiones.datos

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

fun Context.leerDatos(archivo: String): String = assets.open("datos/$archivo").bufferedReader().use { it.readText() }

fun sincronizador(contexto: Context) = Sincronizador(Base.de(contexto), Paises.leer(contexto.leerDatos("paises.json")))

/** Descarga diaria en segundo plano. Las fuentes grandes esperan a una red sin límite de datos. */
class Descarga(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {
    override suspend fun doWork(): Result {
        val wifi = inputData.getBoolean(WIFI, false)
        val s = sincronizador(applicationContext)
        s.sembrar { applicationContext.leerDatos("semilla.json") }
        val fallidas = s.actualizar(Fuente.entries.filter { it.soloWifi == wifi })
        return if (fallidas.isNotEmpty() && runAttemptCount < 2) Result.retry() else Result.success()
    }

    companion object {
        private const val WIFI = "wifi"

        fun programar(contexto: Context) {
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
