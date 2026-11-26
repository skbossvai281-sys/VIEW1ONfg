package com.example.control

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.ValueEventListener
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

data class NetworkControlState(
    val isOnline: Boolean = true,
    val transportLabel: String = "Checking...",
    val isMetered: Boolean = false,
    val firebaseRtdbConnected: Boolean = true,
    val firestoreRecoveryState: String = "Connected",
    val reconnectCount: Int = 0,
    val lastOfflineAtMs: Long = 0L,
    val lastReconnectedAtMs: Long = 0L
)

/**
 * Reactive ConnectivityManager monitor + Firebase RTDB & Firestore connection recovery helper
 * with jittered exponential backoff retry support.
 */
class NetworkRecoveryManager(
    context: Context,
    private val firestoreProvider: () -> FirebaseFirestore?,
    private val rtdbRootProvider: () -> DatabaseReference?
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _status = MutableStateFlow(probeCurrentState())
    val status: StateFlow<NetworkControlState> = _status.asStateFlow()

    private val _reconnectEvents = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    val reconnectEvents: SharedFlow<Long> = _reconnectEvents.asSharedFlow()

    private var networkCallbackRegistered = false
    private var rtdbListener: ValueEventListener? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateNetworkState(forceOnline = true)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            updateNetworkState()
        }

        override fun onLost(network: Network) {
            updateNetworkState()
        }

        override fun onUnavailable() {
            updateNetworkState(forceOffline = true)
        }
    }

    fun startMonitoring() {
        val cm = connectivityManager
        if (!networkCallbackRegistered && cm != null) {
            runCatching {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, networkCallback)
                networkCallbackRegistered = true
            }
        }
        attachFirebaseRtdbMonitor()
        updateNetworkState()
    }

    fun stopMonitoring() {
        val cm = connectivityManager
        if (networkCallbackRegistered && cm != null) {
            runCatching { cm.unregisterNetworkCallback(networkCallback) }
            networkCallbackRegistered = false
        }
        val listener = rtdbListener
        if (listener != null) {
            runCatching { rtdbRootProvider()?.child(".info/connected")?.removeEventListener(listener) }
            rtdbListener = null
        }
    }

    private fun attachFirebaseRtdbMonitor() {
        if (rtdbListener != null) return
        val infoRef = runCatching { rtdbRootProvider()?.child(".info/connected") }.getOrNull() ?: return
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val connected = snapshot.getValue(Boolean::class.java) == true
                _status.value = _status.value.copy(
                    firebaseRtdbConnected = connected,
                    firestoreRecoveryState = if (connected && _status.value.isOnline) "Synced" else if (_status.value.isOnline) "Reconnecting" else "Offline Cache"
                )
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }
        runCatching {
            infoRef.addValueEventListener(listener)
            rtdbListener = listener
        }
    }

    fun updateNetworkState(forceOnline: Boolean? = null, forceOffline: Boolean? = null) {
        val prevOnline = _status.value.isOnline
        val probed = probeCurrentState()
        val effectiveOnline = when {
            forceOffline == true -> false
            forceOnline == true -> true
            else -> probed.isOnline
        }
        val now = System.currentTimeMillis()
        val reconnected = !prevOnline && effectiveOnline
        val wentOffline = prevOnline && !effectiveOnline

        _status.value = _status.value.copy(
            isOnline = effectiveOnline,
            transportLabel = if (effectiveOnline) probed.transportLabel else "Offline",
            isMetered = probed.isMetered,
            firestoreRecoveryState = when {
                !effectiveOnline -> "Offline Queue Active"
                reconnected -> "Recovering Connection..."
                else -> "Connected"
            },
            reconnectCount = if (reconnected) _status.value.reconnectCount + 1 else _status.value.reconnectCount,
            lastOfflineAtMs = if (wentOffline) now else _status.value.lastOfflineAtMs,
            lastReconnectedAtMs = if (reconnected) now else _status.value.lastReconnectedAtMs
        )

        if (reconnected) {
            scope.launch {
                recoverFirebaseConnection()
                _reconnectEvents.tryEmit(now)
            }
        }
    }

    suspend fun recoverFirebaseConnection(): Boolean {
        val db = firestoreProvider() ?: return false
        return runCatching {
            db.enableNetwork().await()
            runCatching { rtdbRootProvider()?.database?.goOnline() }
            _status.value = _status.value.copy(firestoreRecoveryState = "Recovered & Online")
            true
        }.getOrElse {
            _status.value = _status.value.copy(firestoreRecoveryState = "Recovery Pending Retry")
            false
        }
    }

    private fun probeCurrentState(): NetworkControlState {
        return try {
            val cm = connectivityManager ?: return NetworkControlState(isOnline = false, transportLabel = "Offline")
            val active = cm.activeNetwork ?: return NetworkControlState(isOnline = false, transportLabel = "Offline")
            val caps = cm.getNetworkCapabilities(active)
                ?: return NetworkControlState(isOnline = false, transportLabel = "Offline")
            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val transport = when {
                !hasInternet -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Connected"
            }
            NetworkControlState(
                isOnline = hasInternet,
                transportLabel = transport,
                isMetered = cm.isActiveNetworkMetered
            )
        } catch (_: Throwable) {
            NetworkControlState(isOnline = false, transportLabel = "Offline")
        }
    }

    companion object {
        suspend fun <T> retryWithExponentialBackoff(
            maxAttempts: Int = 3,
            initialDelayMs: Long = 350L,
            maxDelayMs: Long = 4_000L,
            factor: Double = 2.0,
            shouldRetry: (Throwable) -> Boolean = { it !is SecurityException && it !is IllegalArgumentException },
            block: suspend (attempt: Int) -> T
        ): Result<T> {
            var currentDelay = initialDelayMs
            var lastError: Throwable? = null
            for (attempt in 1..maxAttempts.coerceAtLeast(1)) {
                try {
                    return Result.success(block(attempt))
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    lastError = t
                    if (attempt >= maxAttempts || !shouldRetry(t)) {
                        return Result.failure(t)
                    }
                    val jitter = Random.nextLong(0L, 120L)
                    delay((currentDelay + jitter).coerceAtMost(maxDelayMs))
                    currentDelay = (currentDelay * factor).toLong().coerceAtMost(maxDelayMs)
                }
            }
            return Result.failure(lastError ?: IllegalStateException("Retry exhausted"))
        }
    }
}
