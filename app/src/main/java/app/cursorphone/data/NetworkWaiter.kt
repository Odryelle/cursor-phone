package app.cursorphone.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Ждёт появления сети перед повтором запроса (после сна экрана сеть поднимается не сразу). */
class NetworkWaiter(context: Context) {
    private val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    fun isOnline(): Boolean {
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return isValidated(caps)
    }

    /** VALIDATED — система проверила, что через сеть реально есть интернет, а не только Wi‑Fi. */
    private fun isValidated(caps: NetworkCapabilities): Boolean =
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

    suspend fun awaitOnline(timeoutMs: Long) {
        if (isOnline()) return
        var callback: ConnectivityManager.NetworkCallback? = null
        try {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    val cb = object : ConnectivityManager.NetworkCallback() {
                        override fun onCapabilitiesChanged(
                            network: Network,
                            networkCapabilities: NetworkCapabilities,
                        ) {
                            if (isValidated(networkCapabilities) && cont.isActive) cont.resume(Unit)
                        }
                    }
                    callback = cb
                    manager.registerDefaultNetworkCallback(cb)
                }
            }
        } finally {
            callback?.let { runCatching { manager.unregisterNetworkCallback(it) } }
        }
    }
}
