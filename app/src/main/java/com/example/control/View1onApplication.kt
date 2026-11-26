package com.example.control

import android.app.Application
import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.database
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Coordinates the 7 VIEW1ON App Lifecycle & Control System modules cleanly for a single process.
 */
class AppControlContainer(context: Context) {
    private val appContext = context.applicationContext

    val vault: SecureSessionVault by lazy {
        SecureSessionVault(appContext)
    }

    val lifecycleMonitor: AppLifecycleMonitor by lazy {
        AppLifecycleMonitor(appContext, vault)
    }

    val firestoreDb: FirebaseFirestore? by lazy {
        runCatching {
            FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
        }.getOrNull()
    }

    val rtdbRoot: DatabaseReference? by lazy {
        runCatching { Firebase.database.reference }.getOrNull()
    }

    val networkManager: NetworkRecoveryManager by lazy {
        NetworkRecoveryManager(
            context = appContext,
            firestoreProvider = { firestoreDb },
            rtdbRootProvider = { rtdbRoot }
        )
    }

    val errorReporter: GlobalErrorAndCrashReporter by lazy {
        GlobalErrorAndCrashReporter(
            vault = vault,
            lifecycleMonitor = lifecycleMonitor,
            firestoreProvider = { firestoreDb },
            currentUidProvider = { runCatching { Firebase.auth.currentUser?.uid }.getOrNull() }
        )
    }

    val offlineSyncManager: OfflineSyncQueueManager by lazy {
        OfflineSyncQueueManager(
            vault = vault,
            networkManager = networkManager,
            firestoreProvider = { firestoreDb },
            currentUidProvider = { runCatching { Firebase.auth.currentUser?.uid }.getOrNull() },
            errorReporter = errorReporter
        )
    }

    val sessionManager: SessionControlManager? by lazy {
        firestoreDb?.let { db ->
            SessionControlManager(
                context = appContext,
                vault = vault,
                db = db
            )
        }
    }

    val notificationController: RealTimeNotificationController by lazy {
        RealTimeNotificationController(appContext, vault)
    }

    @Volatile
    private var started = false

    fun initialize(application: Application) {
        if (started) return
        started = true
        lifecycleMonitor.attach(application)
        errorReporter.installUncaughtHandler()
        notificationController.ensureChannelsCreated()
        networkManager.startMonitoring()
        offlineSyncManager.startAutoSync()
        runCatching { sessionManager?.startTokenListener() }
    }

    fun teardown(application: Application) {
        if (!started) return
        started = false
        lifecycleMonitor.detach(application)
        networkManager.stopMonitoring()
        runCatching { sessionManager?.stopTokenListener() }
    }
}

class View1onApplication : Application() {
    val controlContainer: AppControlContainer by lazy { AppControlContainer(this) }

    override fun onCreate() {
        super.onCreate()
        controlContainer.initialize(this)
    }

    override fun onTerminate() {
        controlContainer.teardown(this)
        super.onTerminate()
    }
}

fun Context.view1onControl(): AppControlContainer {
    val app = applicationContext
    return if (app is View1onApplication) {
        app.controlContainer
    } else {
        fallbackHolder.getOrCreate(app)
    }
}

private object fallbackHolder {
    @Volatile
    private var instance: AppControlContainer? = null

    fun getOrCreate(context: Context): AppControlContainer {
        return instance ?: synchronized(this) {
            instance ?: AppControlContainer(context).also { instance = it }
        }
    }
}
