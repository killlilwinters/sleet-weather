package com.sleetweather.core.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which network the phone is on, as Android's number for it. A service without accounts counts requests
 * by internet address, so what it said on one network says nothing about the next. Android gives a new
 * number at every connection, also to the same Wi-Fi: that costs one request at most.
 */
object PhoneNetwork {
    /** For a wait that has nothing to do with the network. */
    const val ANY = -1L
    private const val NONE_YET = 0L

    private val number = MutableStateFlow(NONE_YET)
    private var isWatching = false

    /** Stays at the last one while there is no connection. */
    val changes: StateFlow<Long> = number.asStateFlow()

    fun current(): Long = number.value

    /** Follows the network from now on, for as long as the process lives. Costs nothing between changes. */
    @Synchronized
    fun watch(context: Context) {
        if (isWatching) return
        isWatching = true
        val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        connectivity.activeNetwork?.let { number.value = it.networkHandle }
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                number.value = network.networkHandle
            }
        })
    }
}
