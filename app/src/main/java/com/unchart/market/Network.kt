package com.unchart.market

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Whether the phone reaches the internet, as Android itself checked it, for as long as somebody listens. It decides what
 * the app says and when it reads again; it never stops a request, because a network Android can't check may still work.
 * https://developer.android.com/develop/connectivity/network-ops/reading-network-state
 */
fun connection(context: Context): Flow<Boolean> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            trySend(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        }

        override fun onLost(network: Network) {
            trySend(false)
        }
    }
    // With no network at all Android has nothing to call about: that one is asked.
    if (!hasNetwork(context)) trySend(false)
    manager.registerDefaultNetworkCallback(callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}.distinctUntilChanged().conflate()

/** Whether there is any network to try with. In airplane mode there isn't, so nothing is asked and nothing has to wait. */
fun hasNetwork(context: Context): Boolean = context.getSystemService(ConnectivityManager::class.java).activeNetwork != null
