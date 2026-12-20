package tw.edu.irika.nttueclass.data.local.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.AEADBadTagException

open class SecureCredentialStorage {
    private val prefs: SharedPreferences

    // In-memory volatile caches so UI / Flow collectors never block on Main thread for AES-GCM decryption
    @Volatile
    private var cachedLoggedIn: Boolean? = null

    @Volatile
    private var cachedStudentId: String? = null

    @Volatile
    private var studentIdLoaded: Boolean = false

    @Volatile
    private var cachedSpecialToken: String? = null

    @Volatile
    private var specialTokenLoaded: Boolean = false

    @Volatile
    private var cachedDonationInteger: Long? = null

    @Volatile
    private var cachedLastAppVersionCode: Long? = null

    @Volatile
    private var cachedLastSyncTimestamp: Long? = null

    constructor(context: Context) {
        this.prefs = createEncryptedPrefsWithRecovery(context.applicationContext)
    }

    constructor(prefs: SharedPreferences) {
        this.prefs = prefs
        cachedLoggedIn = prefs.getBoolean(KEY_IS_LOGGED_IN, false)
    }

    /**
     * Pre-warms in-memory caches on an IO dispatcher so subsequent reads on Main never trigger decryption.
     */
    suspend fun warmUp(ioDispatcher: CoroutineDispatcher = Dispatchers.IO) = withContext(ioDispatcher) {
        cachedLoggedIn = prefs.getBoolean(KEY_IS_LOGGED_IN, false)
        cachedStudentId = prefs.getString(KEY_STUDENT_ID, null)
        studentIdLoaded = true
        cachedSpecialToken = prefs.getString(KEY_SPECIAL_TOKEN, null)
        specialTokenLoaded = true
        cachedDonationInteger = prefs.getLong(KEY_DONATION_INTEGER, 0L)
        cachedLastAppVersionCode = prefs.getLong(KEY_LAST_APP_VERSION_CODE, 0L)
        cachedLastSyncTimestamp = prefs.getLong(KEY_LAST_SYNC_TIMESTAMP, 0L)
    }

    companion object {
        private const val PREFS_FILE_NAME = "nttu_secure_credentials_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"

        private const val KEY_STUDENT_ID = "student_id"
        private const val KEY_PASSWORD = "password"
        private const val KEY_LAST_LOGIN_TIMESTAMP = "last_login_timestamp"
        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_SPECIAL_TOKEN = "special_token"
        private const val KEY_DONATION_INTEGER = "donation_integer"
        private const val KEY_LAST_APP_VERSION_CODE = "last_app_version_code"
        private const val KEY_LAST_SYNC_TIMESTAMP = "last_sync_timestamp"

        private fun createEncryptedPrefs(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            return EncryptedSharedPreferences.create(
                context,
                PREFS_FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }

        private fun createEncryptedPrefsWithRecovery(context: Context): SharedPreferences {
            return try {
                createEncryptedPrefs(context)
            } catch (e: Exception) {
                if (e is AEADBadTagException || e is GeneralSecurityException || e.cause is GeneralSecurityException) {
                    clearCorruptedPrefs(context)
                    try {
                        createEncryptedPrefs(context)
                    } catch (_: Exception) {
                        clearCorruptedMasterKey()
                        clearCorruptedPrefs(context)
                        createEncryptedPrefs(context)
                    }
                } else {
                    throw e
                }
            }
        }

        private fun clearCorruptedPrefs(context: Context) {
            runCatching {
                context.deleteSharedPreferences(PREFS_FILE_NAME)
            }.onFailure {
                runCatching {
                    val prefsFile = File(context.applicationInfo.dataDir, "shared_prefs/$PREFS_FILE_NAME.xml")
                    if (prefsFile.exists()) prefsFile.delete()
                }
            }
        }

        private fun clearCorruptedMasterKey() {
            runCatching {
                val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
                keyStore.load(null)
                if (keyStore.containsAlias(MasterKey.DEFAULT_MASTER_KEY_ALIAS)) {
                    keyStore.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
                }
            }
        }
    }

    fun getSpecialToken(): String? {
        if (specialTokenLoaded) return cachedSpecialToken
        return prefs.getString(KEY_SPECIAL_TOKEN, null).also {
            cachedSpecialToken = it
            specialTokenLoaded = true
        }
    }

    fun saveSpecialToken(token: String?) {
        val trimmed = token?.trim()
        cachedSpecialToken = trimmed
        specialTokenLoaded = true
        prefs.edit()
            .putString(KEY_SPECIAL_TOKEN, trimmed)
            .apply()
    }

    fun getDonationInteger(): Long {
        return cachedDonationInteger ?: prefs.getLong(KEY_DONATION_INTEGER, 0L).also {
            cachedDonationInteger = it
        }
    }

    fun saveDonationInteger(value: Long) {
        cachedDonationInteger = value
        prefs.edit()
            .putLong(KEY_DONATION_INTEGER, value)
            .apply()
    }

    fun saveCredentials(studentId: String, password: String) {
        val trimmedId = studentId.trim()
        if (trimmedId.isBlank() || password.isBlank()) return
        cachedStudentId = trimmedId
        studentIdLoaded = true
        cachedLoggedIn = true
        prefs.edit()
            .putString(KEY_STUDENT_ID, trimmedId)
            .putString(KEY_PASSWORD, password)
            .putLong(KEY_LAST_LOGIN_TIMESTAMP, System.currentTimeMillis())
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .apply()
    }

    fun getStudentId(): String? {
        if (studentIdLoaded) return cachedStudentId
        return prefs.getString(KEY_STUDENT_ID, null).also {
            cachedStudentId = it
            studentIdLoaded = true
        }
    }

    fun getPassword(): String? = prefs.getString(KEY_PASSWORD, null)

    fun isLoggedIn(): Boolean {
        return cachedLoggedIn ?: prefs.getBoolean(KEY_IS_LOGGED_IN, false).also {
            cachedLoggedIn = it
        }
    }

    fun clearCredentials() {
        cachedStudentId = null
        studentIdLoaded = true
        cachedLoggedIn = false
        prefs.edit()
            .remove(KEY_STUDENT_ID)
            .remove(KEY_PASSWORD)
            .remove(KEY_LAST_LOGIN_TIMESTAMP)
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .apply()
    }

    fun getLastAppVersionCode(): Long {
        return cachedLastAppVersionCode ?: prefs.getLong(KEY_LAST_APP_VERSION_CODE, 0L).also {
            cachedLastAppVersionCode = it
        }
    }

    fun saveLastAppVersionCode(code: Long) {
        cachedLastAppVersionCode = code
        prefs.edit()
            .putLong(KEY_LAST_APP_VERSION_CODE, code)
            .apply()
    }

    fun getLastSyncTimestamp(): Long {
        return cachedLastSyncTimestamp ?: prefs.getLong(KEY_LAST_SYNC_TIMESTAMP, 0L).also {
            cachedLastSyncTimestamp = it
        }
    }

    fun saveLastSyncTimestamp(timestamp: Long) {
        cachedLastSyncTimestamp = timestamp
        prefs.edit()
            .putLong(KEY_LAST_SYNC_TIMESTAMP, timestamp)
            .apply()
    }
}
