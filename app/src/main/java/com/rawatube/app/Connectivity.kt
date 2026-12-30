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

    fun init(context: Context) {
        runCatching {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching
            online = manager.activeNetwork != null
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { online = true }
                override fun onLost(network: Network) { online = false }
            })
        }
    }
}
