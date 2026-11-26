package com.example.data.security

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID

data class DeviceSnapshot(
    val deviceId: String,
    val deviceType: String,
    val deviceName: String,
    val osVersion: String,
    val networkType: String,
    val ipAddress: String
)

object DeviceClassifier {
    const val TYPE_ANDROID = "Android Device"
    const val TYPE_IOS = "iOS"
    const val TYPE_WINDOWS = "Windows"
    const val TYPE_LAPTOP = "Laptop"
    const val TYPE_DESKTOP = "Desktop"
    const val TYPE_OTHER = "Other"

    fun classify(osHint: String, isLaptopFormFactor: Boolean = false, isDesktopFormFactor: Boolean = false): String {
        val norm = osHint.trim().lowercase()
        return when {
            norm.contains("android") -> TYPE_ANDROID
            norm.contains("ios") || norm.contains("iphone") || norm.contains("ipad") -> TYPE_IOS
            norm.contains("windows") -> TYPE_WINDOWS
            isLaptopFormFactor || norm.contains("macbook") || norm.contains("laptop") -> TYPE_LAPTOP
            isDesktopFormFactor || norm.contains("desktop") || norm.contains("linux") -> TYPE_DESKTOP
            else -> TYPE_OTHER
        }
    }
}

/**
 * Play-Policy compliant device telemetry provider.
 * Uses an app-scoped installation UUID in private SharedPreferences plus non-restricted
 * Build hardware/OS metadata (never IMEI, MAC address, or Build.getSerial()).
 */
class DeviceSecurityTracker(private val context: Context) {

    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getOrCreateInstallationDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        prefs.edit().putString(KEY_DEVICE_ID, created).commit()
        return created
    }

    fun captureSnapshot(): DeviceSnapshot {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL?.trim().orEmpty()
        val displayModel = listOf(manufacturer, model).filter { it.isNotBlank() }.joinToString(" ")
            .ifBlank { "Android Handset" }
        val osVersion = "Android ${Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT}"
        val deviceType = DeviceClassifier.classify("android")
        val networkType = detectNetworkType()
        val ipAddress = detectLocalInterfaceIp() ?: "Protected Network"

        return DeviceSnapshot(
            deviceId = getOrCreateInstallationDeviceId(),
            deviceType = deviceType,
            deviceName = "$displayModel ($osVersion)".take(120),
            osVersion = osVersion.take(40),
            networkType = networkType,
            ipAddress = ipAddress.take(64)
        )
    }

    private fun detectNetworkType(): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "Unknown"
            val network = cm.activeNetwork ?: return "Offline"
            val caps = cm.getNetworkCapabilities(network) ?: return "Unknown"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Connected"
            }
        } catch (_: Exception) {
            "Unknown"
        }
    }

    private fun detectLocalInterfaceIp(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val host = addr.hostAddress
                        if (!host.isNullOrBlank()) return host
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val PREFS_NAME = "view1on_security_prefs"
        const val KEY_DEVICE_ID = "app_device_id"
    }
}

/**
 * Tracks failed login attempts per normalized email to enforce brute-force lockout protection.
 */
class LoginAttemptGuard(
    private val maxFailedAttempts: Int = 5,
    private val lockoutDurationMs: Long = 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class AttemptState(
        val consecutiveFailures: Int = 0,
        val lockedUntilMs: Long = 0L
    )

    private val states = mutableMapOf<String, AttemptState>()

    @Synchronized
    fun checkLockoutRemainingSeconds(email: String): Long {
        val key = email.trim().lowercase()
        val state = states[key] ?: return 0L
        val now = clockMs()
        return if (state.lockedUntilMs > now) {
            ((state.lockedUntilMs - now + 999L) / 1000L).coerceAtLeast(1L)
        } else {
            if (state.lockedUntilMs != 0L) {
                states[key] = AttemptState()
            }
            0L
        }
    }

    /**
     * Records a failed attempt and returns true if this attempt crossed the brute-force alert threshold.
     */
    @Synchronized
    fun recordFailure(email: String): Boolean {
        val key = email.trim().lowercase()
        val now = clockMs()
        val prev = states[key] ?: AttemptState()
        val nextCount = prev.consecutiveFailures + 1
        return if (nextCount >= maxFailedAttempts) {
            states[key] = AttemptState(
                consecutiveFailures = nextCount,
                lockedUntilMs = now + lockoutDurationMs
            )
            true
        } else {
            states[key] = prev.copy(consecutiveFailures = nextCount)
            false
        }
    }

    @Synchronized
    fun reset(email: String) {
        states.remove(email.trim().lowercase())
    }
}
