package ru.mesh.expressive

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.util.Log
import ru.mesh.expressive.data.local.SessionManager

class MeshApplication : Application(), coil.ImageLoaderFactory {
    internal val sessionManager by lazy { SessionManager(this) }

    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .components {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                add(coil.decode.ImageDecoderDecoder.Factory())
            } else {
                add(coil.decode.GifDecoder.Factory())
            }
        }
        .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.35).build() }
        .diskCache {
            coil.disk.DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(100L * 1024 * 1024)
                .build()
        }
        .respectCacheHeaders(true)
        .crossfade(false)
        .build()

    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
        if (sessionManager.bypassVpnForNetwork) bindPhysicalNetwork(this)
    }

    companion object {
        @Volatile
        var appContext: Context? = null
            private set

        // Both setting changes and callback reconciliation run on the main looper.
        private var monitor: PhysicalNetworkMonitor? = null

        fun bindPhysicalNetwork(context: Context) {
            if (monitor != null) return
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val newMonitor = PhysicalNetworkMonitor(cm)
            try {
                monitor = newMonitor
                newMonitor.start()
            } catch (error: RuntimeException) {
                unbindPhysicalNetwork(context)
                Log.w("MeshApp", "Could not monitor VPN routing", error)
            }
        }

        fun unbindPhysicalNetwork(context: Context) {
            monitor?.stop()
            monitor = null
            val cm = context.getSystemService(ConnectivityManager::class.java)
            if (cm.boundNetworkForProcess != null) cm.bindProcessToNetwork(null)
        }
    }
}

private class PhysicalNetworkMonitor(private val cm: ConnectivityManager) {
    private val handler = Handler(Looper.getMainLooper())
    private var active = false
    private val reconcile = Runnable { if (active) updateBinding() }

    private inner class Changes : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = changed()
        override fun onLost(network: Network) = changed()
        private fun changed() {
            handler.removeCallbacks(reconcile)
            handler.post(reconcile)
        }
    }

    private val physical = Changes()
    private val default = Changes()

    fun start() {
        active = true
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        cm.registerNetworkCallback(request, physical, handler)
        cm.registerDefaultNetworkCallback(default, handler)
        updateBinding()
    }

    fun stop() {
        active = false
        handler.removeCallbacks(reconcile)
        listOf(physical, default).forEach { runCatching { cm.unregisterNetworkCallback(it) } }
    }

    private fun updateBinding() {
        val vpn = cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        // Let Android handle Wi-Fi, Ethernet and cellular handovers unless a VPN is actually active.
        val target = if (vpn) cm.allNetworks.mapNotNull { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) return@mapNotNull null
            val rank = directNetworkRank(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            network to rank
        }.maxByOrNull { it.second }?.first else null
        if (cm.boundNetworkForProcess != target && !cm.bindProcessToNetwork(target)) cm.bindProcessToNetwork(null)
    }
}

internal fun directNetworkRank(validated: Boolean, local: Boolean): Int =
    (if (validated) 2 else 0) + (if (local) 1 else 0)
