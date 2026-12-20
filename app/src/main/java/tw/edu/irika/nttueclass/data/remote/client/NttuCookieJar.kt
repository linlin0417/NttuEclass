package tw.edu.irika.nttueclass.data.remote.client

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class NttuCookieJar(
    private var storageFile: File? = null,
    private val cipherProvider: CookiePayloadCipher? = null
) : CookieJar {

    interface CookiePayloadCipher {
        fun encrypt(plaintext: ByteArray): ByteArray
        fun decrypt(ciphertext: ByteArray): ByteArray
        fun resetKey() {}
    }

    private class AndroidKeystoreCookieCipher : CookiePayloadCipher {
        companion object {
            private const val KEY_ALIAS = "nttu_cookie_jar_aes_key"
            private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
            private const val TRANSFORMATION = "AES/GCM/NoPadding"
            private const val IV_LENGTH_BYTES = 12
            private const val TAG_LENGTH_BITS = 128
        }

        private fun getOrCreateKey(): SecretKey {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            keyGen.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return keyGen.generateKey()
        }

        override fun encrypt(plaintext: ByteArray): ByteArray {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plaintext)
            return ByteArray(1 + iv.size + encrypted.size).apply {
                this[0] = iv.size.toByte()
                System.arraycopy(iv, 0, this, 1, iv.size)
                System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
            }
        }

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            require(ciphertext.size > 1 + IV_LENGTH_BYTES) { "Encrypted cookie payload too short" }
            val ivLen = ciphertext[0].toInt() and 0xFF
            require(ivLen in 12..16 && ciphertext.size > 1 + ivLen) { "Invalid GCM IV length" }
            val iv = ciphertext.copyOfRange(1, 1 + ivLen)
            val encrypted = ciphertext.copyOfRange(1 + ivLen, ciphertext.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
            return cipher.doFinal(encrypted)
        }

        override fun resetKey() {
            runCatching {
                val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
                if (keyStore.containsAlias(KEY_ALIAS)) {
                    keyStore.deleteEntry(KEY_ALIAS)
                }
            }
        }
    }

    // Keyed by normalized cookie domain (lowercase, leading dot stripped)
    private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()
    private val diskLock = Any()
    private val persistenceExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "nttu-cookie-persist").apply { isDaemon = true }
    }

    @Volatile
    private var activeCipher: CookiePayloadCipher? = cipherProvider

    @Volatile
    private var initialized: Boolean = false

    @Volatile
    private var persistenceEpoch: Long = 0L

    init {
        storageFile?.let { file ->
            loadFromDisk(file, legacyFile = null)
        }
    }

    fun initPersistence(file: File) {
        synchronized(diskLock) {
            if (initialized && this.storageFile == file) return
            this.storageFile = file
            loadFromDisk(file, legacyFile = null)
            initialized = true
        }
    }

    fun initPersistence(context: Context) {
        val encFile = File(context.filesDir, ENCRYPTED_COOKIES_FILE)
        synchronized(diskLock) {
            if (initialized && this.storageFile == encFile) return
            if (activeCipher == null) {
                activeCipher = runCatching { AndroidKeystoreCookieCipher() }.getOrNull()
            }
            this.storageFile = encFile
            val legacyFile = File(context.filesDir, LEGACY_COOKIES_FILE)
            loadFromDisk(encFile, legacyFile = legacyFile)
            // Always remove legacy plaintext cookie file after migration attempt
            if (legacyFile.exists()) {
                runCatching { legacyFile.delete() }
            }
            if (cookieStore.isNotEmpty()) {
                saveToDiskLocked(encFile)
            }
            initialized = true
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val now = System.currentTimeMillis()
        cookies.forEach { newCookie ->
            val domainKey = normalizeDomain(newCookie.domain)
            val domainCookies = cookieStore.getOrPut(domainKey) { mutableListOf() }
            synchronized(domainCookies) {
                domainCookies.removeAll { it.sameKey(newCookie) }
                if (newCookie.expiresAt > now) {
                    domainCookies.add(newCookie)
                }
            }
        }
        scheduleSaveToDisk()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        var modified = false
        val matched = mutableListOf<Cookie>()

        for ((domainKey, cookies) in cookieStore) {
            if (!domainMatches(url.host, domainKey)) continue
            synchronized(cookies) {
                val initialSize = cookies.size
                cookies.removeAll { it.expiresAt < now }
                if (cookies.size != initialSize) {
                    modified = true
                }
                for (cookie in cookies) {
                    if (cookie.matches(url)) {
                        matched.add(cookie)
                    }
                }
            }
        }
        if (modified) {
            scheduleSaveToDisk()
        }
        return matched
    }

    fun hasValidSession(): Boolean {
        val now = System.currentTimeMillis()
        for ((domainKey, cookies) in cookieStore) {
            if (!domainMatches(DEFAULT_HOST, domainKey)) continue
            synchronized(cookies) {
                if (cookies.any {
                        it.name.equals("PHPSESSID", ignoreCase = true) &&
                            it.value.isNotBlank() &&
                            it.expiresAt > now
                    }
                ) {
                    return true
                }
            }
        }
        return false
    }

    fun flushPersistence() {
        persistenceExecutor.submit {}.get()
    }

    fun clearSession() {
        synchronized(diskLock) {
            persistenceEpoch++
            cookieStore.clear()
            storageFile?.let { file ->
                runCatching {
                    if (file.exists()) file.delete()
                    val tempFile = File(file.parentFile, "${file.name}.tmp")
                    if (tempFile.exists()) tempFile.delete()
                }
            }
        }
    }

    private fun scheduleSaveToDisk() {
        val file = storageFile ?: return
        val epoch = persistenceEpoch
        persistenceExecutor.execute {
            synchronized(diskLock) {
                if (epoch != persistenceEpoch || storageFile != file) return@synchronized
                saveToDiskLocked(file)
            }
        }
    }

    private fun loadFromDisk(file: File, legacyFile: File?) {
        synchronized(diskLock) {
            val loadedEncrypted = if (file.exists()) {
                loadEncryptedFile(file)
            } else {
                false
            }
            if (!loadedEncrypted && legacyFile != null && legacyFile.exists()) {
                runCatching {
                    val plaintext = legacyFile.readText(StandardCharsets.UTF_8)
                    parseAndPopulateJson(plaintext)
                }
            }
        }
    }

    private fun loadEncryptedFile(file: File): Boolean {
        return try {
            val bytes = file.readBytes()
            if (bytes.isEmpty()) {
                runCatching { file.delete() }
                return false
            }
            val cipher = activeCipher
            val plaintextBytes = if (cipher != null) {
                cipher.decrypt(bytes)
            } else {
                bytes
            }
            parseAndPopulateJson(String(plaintextBytes, StandardCharsets.UTF_8))
            true
        } catch (e: Exception) {
            // Corrupted or undecryptable cookie file (e.g. AEADBadTagException / keystore invalidation): discard safely
            runCatching { file.delete() }
            if (e is InvalidKeyException || e is UnrecoverableKeyException ||
                e.cause is InvalidKeyException || e.cause is UnrecoverableKeyException
            ) {
                runCatching { activeCipher?.resetKey() }
            }
            false
        }
    }

    private fun parseAndPopulateJson(content: String) {
        if (content.isBlank()) return
        val rootJson = JSONObject(content)
        val now = System.currentTimeMillis()
        val keys = rootJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val cookieArray = rootJson.optJSONArray(key) ?: continue
            for (i in 0 until cookieArray.length()) {
                val cookieJson = cookieArray.optJSONObject(i) ?: continue
                val cookie = parseCookieFromJson(cookieJson) ?: continue
                if (cookie.expiresAt <= now) continue
                val domainKey = normalizeDomain(cookie.domain)
                val existing = cookieStore.getOrPut(domainKey) { mutableListOf() }
                synchronized(existing) {
                    existing.removeAll { it.sameKey(cookie) }
                    existing.add(cookie)
                }
            }
        }
    }

    private fun saveToDiskLocked(file: File) {
        try {
            val rootJson = JSONObject()
            val now = System.currentTimeMillis()
            for ((domainKey, cookies) in cookieStore) {
                val array = JSONArray()
                synchronized(cookies) {
                    for (cookie in cookies) {
                        if (cookie.expiresAt > now) {
                            array.put(cookieToJson(cookie))
                        }
                    }
                }
                if (array.length() > 0) {
                    rootJson.put(domainKey, array)
                }
            }

            val parent = file.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }

            val rawBytes = rootJson.toString().toByteArray(StandardCharsets.UTF_8)
            val cipher = activeCipher
            val payloadBytes = if (cipher != null) {
                try {
                    cipher.encrypt(rawBytes)
                } catch (_: GeneralSecurityException) {
                    // Keystore key invalidated or corrupted: clear stale file, regenerate key, and retry once
                    runCatching { file.delete() }
                    runCatching { cipher.resetKey() }
                    cipher.encrypt(rawBytes)
                }
            } else {
                rawBytes
            }

            val tempFile = File(file.parentFile, "${file.name}.tmp")
            tempFile.writeBytes(payloadBytes)
            // Atomic replace without deleting target file first
            try {
                Files.move(
                    tempFile.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tempFile.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } catch (_: Exception) {
            // Keep app running on persistence failure
        }
    }

    private fun Cookie.sameKey(other: Cookie): Boolean {
        return name == other.name &&
            path == other.path &&
            normalizeDomain(domain) == normalizeDomain(other.domain)
    }

    private fun normalizeDomain(domain: String): String =
        domain.trim().lowercase().removePrefix(".")

    private fun domainMatches(requestHost: String, cookieDomain: String): Boolean {
        val host = requestHost.lowercase()
        val domain = cookieDomain.lowercase()
        return host == domain || host.endsWith(".$domain")
    }

    private fun cookieToJson(cookie: Cookie): JSONObject {
        return JSONObject().apply {
            put("name", cookie.name)
            put("value", cookie.value)
            put("expiresAt", cookie.expiresAt)
            put("domain", cookie.domain)
            put("path", cookie.path)
            put("secure", cookie.secure)
            put("httpOnly", cookie.httpOnly)
            put("hostOnly", cookie.hostOnly)
        }
    }

    private fun parseCookieFromJson(json: JSONObject): Cookie? {
        return try {
            val name = json.getString("name")
            val value = json.getString("value")
            val expiresAt = json.optLong("expiresAt", Long.MAX_VALUE)
            val domain = json.getString("domain")
            val path = json.optString("path", "/")
            val secure = json.optBoolean("secure", false)
            val httpOnly = json.optBoolean("httpOnly", false)
            val hostOnly = json.optBoolean("hostOnly", false)

            val builder = Cookie.Builder()
                .name(name)
                .value(value)
                .expiresAt(expiresAt)
                .path(path)

            if (hostOnly) {
                builder.hostOnlyDomain(domain)
            } else {
                builder.domain(domain)
            }

            if (secure) builder.secure()
            if (httpOnly) builder.httpOnly()

            builder.build()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val ENCRYPTED_COOKIES_FILE = "nttu_cookies.enc"
        const val LEGACY_COOKIES_FILE = "nttu_cookies.json"
        private const val DEFAULT_HOST = "eclass2.nttu.edu.tw"
    }
}
