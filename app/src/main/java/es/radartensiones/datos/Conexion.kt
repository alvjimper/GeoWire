package es.radartensiones.datos

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Si el móvil tiene red. Emite al momento y cada vez que cambia. */
fun conexion(contexto: Context): Flow<Boolean> = callbackFlow {
    val gestor = contexto.getSystemService(ConnectivityManager::class.java)
    val oyente = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { trySend(true) }
        override fun onLost(network: Network) { trySend(false) }
    }
    trySend(gestor.activeNetwork != null)
    gestor.registerDefaultNetworkCallback(oyente)
    awaitClose { gestor.unregisterNetworkCallback(oyente) }
}.distinctUntilChanged()
