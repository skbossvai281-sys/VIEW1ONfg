package com.example.control

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

enum class AppLifecyclePhase(val label: String) {
    OPENED("App Open"),
    FOREGROUND("App Foreground"),
    RESUMED("App Resumed"),
    PAUSED("App Paused"),
    BACKGROUND("App Background"),
    SCREEN_LOCKED("Screen Locked"),
    CLOSED("App Close")
}

data class LifecycleEventEntry(
    val phase: AppLifecyclePhase,
    val detail: String,
    val timestampMs: Long
)

data class AppLifecycleSnapshot(
    val currentPhase: AppLifecyclePhase = AppLifecyclePhase.OPENED,
    val isForeground: Boolean = true,
    val isResumed: Boolean = false,
    val isScreenLocked: Boolean = false,
    val openCount: Int = 1,
    val lastOpenedAtMs: Long = System.currentTimeMillis(),
    val lastBackgroundAtMs: Long = 0L,
    val lastScreenLockAtMs: Long = 0L,
    val recentEvents: List<LifecycleEventEntry> = emptyList()
)

/**
 * Monitors full Android lifecycle transitions (Open, Foreground, Resume, Pause,
 * Background, Screen Lock/Unlock, and Process Close/Trim) without background polling drain.
 */
class AppLifecycleMonitor(
    private val context: Context,
    private val vault: SecureSessionVault,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : Application.ActivityLifecycleCallbacks, ComponentCallbacks2 {

    private val appContext = context.applicationContext
    private val startedActivityCount = AtomicInteger(0)
    private val resumedActivityCount = AtomicInteger(0)
    private var receiverRegistered = false
    private var attached = false

    private val _state = MutableStateFlow(
        AppLifecycleSnapshot(
            openCount = vault.preservedState.value.openCount.coerceAtLeast(1),
            lastOpenedAtMs = clockMs(),
            lastBackgroundAtMs = vault.preservedState.value.lastBackgroundAtMs,
            isScreenLocked = checkKeyguardLocked()
        )
    )
    val state: StateFlow<AppLifecycleSnapshot> = _state.asStateFlow()

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> onScreenLockedDetected("Screen turned off / locked")
                Intent.ACTION_SCREEN_ON -> {
                    if (checkKeyguardLocked()) {
                        onScreenLockedDetected("Screen awake on lockscreen")
                    }
                }
                Intent.ACTION_USER_PRESENT -> onScreenUnlockedDetected("Device unlocked by user")
            }
        }
    }

    fun attach(application: Application) {
        if (attached) return
        attached = true
        val initialOpenCount = vault.preservedState.value.openCount + 1
        vault.savePreservedState { it.copy(openCount = initialOpenCount) }
        _state.value = _state.value.copy(openCount = initialOpenCount)
        recordPhase(AppLifecyclePhase.OPENED, "Process initialized (launch #$initialOpenCount)")
        application.registerActivityLifecycleCallbacks(this)
        application.registerComponentCallbacks(this)
        registerScreenReceiver()
    }

    fun detach(application: Application) {
        if (!attached) return
        attached = false
        runCatching { application.unregisterActivityLifecycleCallbacks(this) }
        runCatching { application.unregisterComponentCallbacks(this) }
        unregisterScreenReceiver()
    }

    private fun registerScreenReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(screenReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    private fun unregisterScreenReceiver() {
        if (!receiverRegistered) return
        runCatching { appContext.unregisterReceiver(screenReceiver) }
        receiverRegistered = false
    }

    fun checkKeyguardLocked(): Boolean {
        return runCatching {
            val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.isKeyguardLocked == true
        }.getOrDefault(false)
    }

    fun onScreenLockedDetected(reason: String = "Device screen locked") {
        val now = clockMs()
        _state.value = _state.value.copy(
            currentPhase = AppLifecyclePhase.SCREEN_LOCKED,
            isScreenLocked = true,
            lastScreenLockAtMs = now
        )
        appendEvent(AppLifecyclePhase.SCREEN_LOCKED, reason, now)
    }

    fun onScreenUnlockedDetected(reason: String = "Device unlocked") {
        val now = clockMs()
        val isFg = startedActivityCount.get() > 0
        val nextPhase = when {
            resumedActivityCount.get() > 0 -> AppLifecyclePhase.RESUMED
            isFg -> AppLifecyclePhase.FOREGROUND
            else -> AppLifecyclePhase.BACKGROUND
        }
        _state.value = _state.value.copy(
            currentPhase = nextPhase,
            isScreenLocked = false,
            isForeground = isFg
        )
        appendEvent(nextPhase, reason, now)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (startedActivityCount.get() == 0) {
            recordPhase(AppLifecyclePhase.OPENED, "${activity.javaClass.simpleName} created")
        }
    }

    override fun onActivityStarted(activity: Activity) {
        val count = startedActivityCount.incrementAndGet()
        if (count == 1) {
            val locked = checkKeyguardLocked()
            _state.value = _state.value.copy(
                isForeground = true,
                isScreenLocked = locked
            )
            recordPhase(AppLifecyclePhase.FOREGROUND, "${activity.javaClass.simpleName} entered foreground")
        }
    }

    override fun onActivityResumed(activity: Activity) {
        resumedActivityCount.incrementAndGet()
        val locked = checkKeyguardLocked()
        _state.value = _state.value.copy(
            isForeground = true,
            isResumed = true,
            isScreenLocked = locked
        )
        recordPhase(
            if (locked) AppLifecyclePhase.SCREEN_LOCKED else AppLifecyclePhase.RESUMED,
            "${activity.javaClass.simpleName} resumed"
        )
    }

    override fun onActivityPaused(activity: Activity) {
        val count = resumedActivityCount.decrementAndGet().coerceAtLeast(0)
        resumedActivityCount.set(count)
        if (count == 0) {
            _state.value = _state.value.copy(isResumed = false)
            recordPhase(AppLifecyclePhase.PAUSED, "${activity.javaClass.simpleName} paused")
        }
    }

    override fun onActivityStopped(activity: Activity) {
        val count = startedActivityCount.decrementAndGet().coerceAtLeast(0)
        startedActivityCount.set(count)
        if (count == 0) {
            val now = clockMs()
            vault.savePreservedState { it.copy(lastBackgroundAtMs = now) }
            _state.value = _state.value.copy(
                isForeground = false,
                lastBackgroundAtMs = now
            )
            recordPhase(AppLifecyclePhase.BACKGROUND, "Moved to background cleanly")
        }
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
        val preserved = vault.preservedState.value
        outState.putString("view1on_last_route", preserved.lastRoute)
        outState.putString("view1on_selected_category", preserved.selectedCategory)
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (activity.isFinishing && startedActivityCount.get() == 0) {
            recordPhase(AppLifecyclePhase.CLOSED, "${activity.javaClass.simpleName} closed")
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        appendEvent(AppLifecyclePhase.PAUSED, "System low-memory callback received", clockMs())
    }

    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && _state.value.isForeground) {
            val now = clockMs()
            _state.value = _state.value.copy(isForeground = false, lastBackgroundAtMs = now)
            appendEvent(AppLifecyclePhase.BACKGROUND, "Trim memory UI hidden (level=$level)", now)
        }
    }

    private fun recordPhase(phase: AppLifecyclePhase, detail: String) {
        val now = clockMs()
        _state.value = _state.value.copy(currentPhase = phase)
        appendEvent(phase, detail, now)
    }

    private fun appendEvent(phase: AppLifecyclePhase, detail: String, nowMs: Long) {
        val entry = LifecycleEventEntry(phase = phase, detail = detail, timestampMs = nowMs)
        val updated = (listOf(entry) + _state.value.recentEvents).take(15)
        _state.value = _state.value.copy(recentEvents = updated)
    }
}
