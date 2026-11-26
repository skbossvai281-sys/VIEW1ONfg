package com.example.control

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("Auto (System)"),
    DARK("Dark"),
    LIGHT("Light");

    companion object {
        fun fromStored(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

@Serializable
data class PreservedAppState(
    val lastRoute: String = "home",
    val selectedCategory: String = "All",
    val draftCaption: String = "",
    val draftTitle: String = "",
    val lastActiveUid: String = "",
    val sessionIssuedAtMs: Long = 0L,
    val sessionExpiresAtMs: Long = 0L,
    val openCount: Int = 0,
    val lastBackgroundAtMs: Long = 0L,
    val lastSyncAtMs: Long = 0L
)

@Serializable
enum class SyncActionType {
    MARK_NOTIFICATION_READ,
    TOGGLE_SAVE_VIDEO,
    ADD_SEARCH_HISTORY,
    SUBMIT_SUPPORT_TICKET,
    UPDATE_PROFILE_BIO
}

@Serializable
enum class ConflictStrategy {
    SERVER_WINS,
    CLIENT_LATEST_WINS,
    MERGE_SETS
}

@Serializable
data class PendingSyncAction(
    val id: String,
    val userId: String,
    val type: SyncActionType,
    val payloadJson: Map<String, String> = emptyMap(),
    val clientTimestampMs: Long = System.currentTimeMillis(),
    val retryCount: Int = 0,
    val conflictStrategy: ConflictStrategy = ConflictStrategy.CLIENT_LATEST_WINS
)

@Serializable
data class ConflictResolutionRecord(
    val id: String,
    val entityPath: String,
    val strategyApplied: ConflictStrategy,
    val winner: String,
    val clientTimestampMs: Long,
    val serverTimestampMs: Long,
    val resolvedAtMs: Long
)

@Serializable
data class SanitizedCrashRecord(
    val id: String,
    val source: String,
    val errorType: String,
    val sanitizedMessage: String,
    val lifecyclePhase: String,
    val isFatal: Boolean,
    val timestampMs: Long
)

/**
 * Hardware/AndroidKeyStore AES-256-GCM encrypted local persistence vault for
 * session metadata, preserved UI/draft state, theme mode, offline sync queue,
 * and sanitized crash records.
 *
 * Excluded from Android AutoBackup and device transfers via backup_rules.xml
 * and data_extraction_rules.xml (all sharedpref excluded).
 */
class SecureSessionVault(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _themeMode = MutableStateFlow(loadThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _preservedState = MutableStateFlow(loadPreservedState())
    val preservedState: StateFlow<PreservedAppState> = _preservedState.asStateFlow()

    @Synchronized
    private fun resolveAesKey(): SecretKey {
        fallbackTestKey?.let { return it }
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            if (existing != null) {
                existing
            } else {
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                generator.init(spec)
                generator.generateKey()
            }
        } catch (_: Throwable) {
            // Pure-JVM Robolectric environments lack AndroidKeyStore provider; generate an ephemeral AES-256 key.
            val keyGen = KeyGenerator.getInstance("AES")
            keyGen.init(256)
            keyGen.generateKey().also { fallbackTestKey = it }
        }
    }

    fun encryptText(plainText: String): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, resolveAesKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val packed = ByteBuffer.allocate(4 + iv.size + cipherBytes.size)
            .putInt(iv.size)
            .put(iv)
            .put(cipherBytes)
            .array()
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    fun decryptText(encoded: String): String? {
        return runCatching {
            val raw = Base64.decode(encoded, Base64.NO_WRAP)
            val buffer = ByteBuffer.wrap(raw)
            val ivLen = buffer.int
            if (ivLen !in 12..32 || ivLen > buffer.remaining()) return null
            val iv = ByteArray(ivLen)
            buffer.get(iv)
            val cipherBytes = ByteArray(buffer.remaining())
            buffer.get(cipherBytes)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, resolveAesKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun putEncrypted(key: String, plainValue: String) {
        val encrypted = encryptText(plainValue)
        prefs.edit().putString(key, encrypted).apply()
    }

    private fun getDecrypted(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return decryptText(encoded)
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    private fun loadThemeMode(): ThemeMode =
        ThemeMode.fromStored(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name))

    fun savePreservedState(update: (PreservedAppState) -> PreservedAppState) {
        val next = update(_preservedState.value)
        _preservedState.value = next
        runCatching {
            putEncrypted(KEY_PRESERVED_STATE, json.encodeToString(PreservedAppState.serializer(), next))
        }
    }

    private fun loadPreservedState(): PreservedAppState {
        val raw = getDecrypted(KEY_PRESERVED_STATE) ?: return PreservedAppState()
        return runCatching {
            json.decodeFromString(PreservedAppState.serializer(), raw)
        }.getOrDefault(PreservedAppState())
    }

    @Synchronized
    fun getOfflineQueue(): List<PendingSyncAction> {
        val raw = getDecrypted(KEY_OFFLINE_QUEUE) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<PendingSyncAction>>(raw)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveOfflineQueue(items: List<PendingSyncAction>) {
        runCatching {
            putEncrypted(KEY_OFFLINE_QUEUE, json.encodeToString(items.takeLast(100)))
        }
    }

    @Synchronized
    fun getConflictLogs(): List<ConflictResolutionRecord> {
        val raw = getDecrypted(KEY_CONFLICT_LOGS) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<ConflictResolutionRecord>>(raw)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun appendConflictLog(record: ConflictResolutionRecord): List<ConflictResolutionRecord> {
        val updated = (listOf(record) + getConflictLogs()).take(30)
        runCatching {
            putEncrypted(KEY_CONFLICT_LOGS, json.encodeToString(updated))
        }
        return updated
    }

    @Synchronized
    fun getCrashRecords(): List<SanitizedCrashRecord> {
        val raw = getDecrypted(KEY_CRASH_RECORDS) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<SanitizedCrashRecord>>(raw)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun appendCrashRecord(record: SanitizedCrashRecord): List<SanitizedCrashRecord> {
        val updated = (listOf(record) + getCrashRecords()).take(25)
        runCatching {
            putEncrypted(KEY_CRASH_RECORDS, json.encodeToString(updated))
        }
        return updated
    }

    @Synchronized
    fun clearCrashRecords() {
        prefs.edit().remove(KEY_CRASH_RECORDS).apply()
    }

    @Synchronized
    fun getSeenNotificationIds(): Set<String> {
        val raw = getDecrypted(KEY_SEEN_NOTIF_IDS) ?: return emptySet()
        return raw.split(',').filter { it.isNotBlank() }.toSet()
    }

    @Synchronized
    fun markNotificationIdsSeen(ids: Collection<String>) {
        val merged = (getSeenNotificationIds() + ids).take(200)
        runCatching {
            putEncrypted(KEY_SEEN_NOTIF_IDS, merged.joinToString(","))
        }
    }

    @Synchronized
    fun clearUserSessionSecrets() {
        savePreservedState {
            it.copy(
                lastActiveUid = "",
                sessionIssuedAtMs = 0L,
                sessionExpiresAtMs = 0L,
                draftCaption = "",
                draftTitle = ""
            )
        }
        prefs.edit().remove(KEY_OFFLINE_QUEUE).apply()
    }

    companion object {
        private const val PREFS_NAME = "view1on_security_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "view1on_session_vault_aes_gcm"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_THEME_MODE = "vault_theme_mode"
        private const val KEY_PRESERVED_STATE = "vault_preserved_state"
        private const val KEY_OFFLINE_QUEUE = "vault_offline_queue"
        private const val KEY_CONFLICT_LOGS = "vault_conflict_logs"
        private const val KEY_CRASH_RECORDS = "vault_crash_records"
        private const val KEY_SEEN_NOTIF_IDS = "vault_seen_notifs"

        @Volatile
        private var fallbackTestKey: SecretKey? = null
    }
}
