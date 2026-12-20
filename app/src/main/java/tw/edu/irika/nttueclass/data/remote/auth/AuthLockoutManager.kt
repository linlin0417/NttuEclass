package tw.edu.irika.nttueclass.data.remote.auth

import android.content.Context
import android.content.SharedPreferences

class AuthLockoutManager(private val prefs: SharedPreferences) {

    private val lock = Any()

    constructor(context: Context) : this(
        context.getSharedPreferences("nttu_auth_lockout_prefs", Context.MODE_PRIVATE)
    )

    companion object {
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_TIMESTAMP = "lockout_timestamp"
        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_DURATION_MS = 30 * 60 * 1000L // 30 分鐘 (毫秒)
    }

    /**
     * 檢測當前是否處於本地熔斷冷卻中 (純狀態查詢，無副作用)
     */
    fun isLockedOut(): Boolean = synchronized(lock) {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_TIMESTAMP, 0L)
        System.currentTimeMillis() < lockoutUntil
    }

    /**
     * 取得冷卻鎖定剩餘秒數 (純狀態查詢，無副作用)
     */
    fun getRemainingLockoutSeconds(): Long = synchronized(lock) {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_TIMESTAMP, 0L)
        val diff = lockoutUntil - System.currentTimeMillis()
        if (diff > 0) (diff + 999) / 1000 else 0L
    }

    fun getUnlockAtMillis(): Long = synchronized(lock) {
        prefs.getLong(KEY_LOCKOUT_TIMESTAMP, 0L)
    }

    /**
     * 取得連續密碼錯誤次數 (純狀態查詢，若冷卻已過期視為 0，無副作用)
     */
    fun getConsecutiveFailures(): Int = synchronized(lock) {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_TIMESTAMP, 0L)
        val now = System.currentTimeMillis()
        if (lockoutUntil != 0L && now >= lockoutUntil) {
            return@synchronized 0
        }
        prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
    }

    /**
     * 取得剩餘安全嘗試次數 (最多 5 次)
     */
    fun getRemainingAttempts(): Int = synchronized(lock) {
        maxOf(0, MAX_FAILED_ATTEMPTS - getConsecutiveFailures())
    }

    /**
     * 是否需要顯示警示提示 (失敗 >= 3 次)
     */
    fun shouldWarnUser(): Boolean = synchronized(lock) {
        getConsecutiveFailures() in 3 until MAX_FAILED_ATTEMPTS
    }

    /**
     * 記錄一次密碼錯誤失敗 (明確狀態變更方法，執行緒安全)
     */
    fun recordFailure(): Int = synchronized(lock) {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_TIMESTAMP, 0L)
        val now = System.currentTimeMillis()
        val baseAttempts = if (lockoutUntil != 0L && now >= lockoutUntil) 0 else prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
        val current = baseAttempts + 1
        val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, current)
        if (current >= MAX_FAILED_ATTEMPTS) {
            editor.putLong(KEY_LOCKOUT_TIMESTAMP, now + LOCKOUT_DURATION_MS)
        } else if (lockoutUntil != 0L && now >= lockoutUntil) {
            editor.remove(KEY_LOCKOUT_TIMESTAMP)
        }
        editor.apply()
        current
    }

    /**
     * 記錄伺服器回傳的帳號鎖定狀態並持久化到期時間 (執行緒安全)
     */
    fun recordServerLockout(durationMs: Long): Long = synchronized(lock) {
        val safeDurationMs = durationMs.coerceAtLeast(60_000L)
        val now = System.currentTimeMillis()
        val existingUntil = prefs.getLong(KEY_LOCKOUT_TIMESTAMP, 0L)
        val newUntil = maxOf(existingUntil, now + safeDurationMs)
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, MAX_FAILED_ATTEMPTS)
            .putLong(KEY_LOCKOUT_TIMESTAMP, newUntil)
            .apply()
        newUntil
    }

    /**
     * 清理已過期的冷卻狀態 (明確清理方法，執行緒安全)
     */
    fun cleanExpiredLockout(): Boolean = synchronized(lock) {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_TIMESTAMP, 0L)
        val now = System.currentTimeMillis()
        if (lockoutUntil != 0L && now >= lockoutUntil) {
            resetFailures()
            return@synchronized true
        }
        false
    }

    /**
     * 登入成功時立即重置所有失敗狀態
     */
    fun recordSuccess() = synchronized(lock) {
        resetFailures()
    }

    fun resetFailures() = synchronized(lock) {
        prefs.edit()
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_LOCKOUT_TIMESTAMP)
            .apply()
    }
}
