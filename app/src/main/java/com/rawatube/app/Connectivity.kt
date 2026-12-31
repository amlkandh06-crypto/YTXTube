package com.rawatube.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * One answer to "is there a network right now", shared by the screens that have to say so.
 *
 * Before this, every screen guessed from the exception it got, and nothing ever retried on
 * its own when the connection came back: the user was left looking at a spinner or a blank
 * tab until he switched tabs by hand.
 */
object Connectivity {

    /** True while the system reports a default network. Compose state, so screens can react. */
    var online by mutableStateOf(true)
        private set

    /** True while the connection the system is using is mobile data rather than Wi-Fi. */
    var onMobile by mutableStateOf(false)
        private set

    fun init(context: Context) {
        runCatching {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching
            online = manager.activeNetwork != null
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { online = true }

                override fun onCapabilitiesChanged(network: Network, caps: android.net.NetworkCapabilities) {
                    onMobile = caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
                }

                // Not "false" on its own. When the phone moves from Wi-Fi to mobile data the
                // new network can be reported as available before the old one is reported lost,
                // and the app then sat on "no connection" with a working connection. The
                // callback only says which network went away; the manager still knows whether
                // any default network is left.
                override fun onLost(network: Network) {
                    online = manager.activeNetwork != null
                }
            })
        }
    }
}
