package com.example.data.firebase

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors real-time device network connectivity via [ConnectivityManager] so the app can
 * switch to non-blocking offline writes and show offline header indicators immediately.
 */
class NetworkConnectivityMonitor(context: Context) {

    private val connectivityManager: ConnectivityManager? =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _isOnline = MutableStateFlow(evaluateOnlineState())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private var callbackRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refresh()
        }

        override fun onLost(network: Network) {
            refresh()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            refresh()
        }

        override fun onUnavailable() {
            _isOnline.value = false
        }
    }

    init {
        val cm = connectivityManager
        if (cm != null) {
            runCatching {
                cm.registerDefaultNetworkCallback(networkCallback)
                callbackRegistered = true
            }.onFailure { err ->
                Log.w(TAG, "Nepodařilo se zaregistrovat NetworkCallback: ${err.message}")
            }
        }
    }

    fun refresh(): Boolean {
        val online = evaluateOnlineState()
        _isOnline.value = online
        return online
    }

    fun stop() {
        if (!callbackRegistered) return
        val cm = connectivityManager ?: return
        runCatching {
            cm.unregisterNetworkCallback(networkCallback)
        }
        callbackRegistered = false
    }

    private fun evaluateOnlineState(): Boolean {
        val cm = connectivityManager ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return hasInternet && isValidated
    }

    companion object {
        private const val TAG = "NetworkConnectivityMon"
    }
}
