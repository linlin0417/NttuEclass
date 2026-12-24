package tw.edu.irika.nttueclass.data.remote.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.testutil.FakeSecureCredentialStorage
import tw.edu.irika.nttueclass.testutil.createFakePrefs

class AuthSessionManagerTest {

    @Test
    fun expiredLockoutAutomaticallyRestoresAuthenticatedOrLoggedOutState() {
        val storage = FakeSecureCredentialStorage().apply {
            saveCredentials("11411188", "secret")
        }
        val lockoutStore = mutableMapOf<String, Any?>()
        val lockoutManager = AuthLockoutManager(createFakePrefs(lockoutStore))
        val sessionManager = AuthSessionManager(storage, lockoutManager)

        // Simulate expired lockout timestamp
        val pastUnlockAt = System.currentTimeMillis() - 1000L
        lockoutStore["failed_attempts"] = 5
        lockoutStore["lockout_timestamp"] = pastUnlockAt
        sessionManager.onLockedOut("11411188", pastUnlockAt)

        assertTrue(sessionManager.refreshLockoutStateIfExpired())
        assertEquals(SessionState.Authenticated("11411188"), sessionManager.sessionState.value)
        assertTrue(sessionManager.isAuthenticated())
        assertFalse(lockoutManager.isLockedOut())
    }

    @Test
    fun expiredLockoutWhenLoggedOutRestoresLoggedOutState() {
        val storage = FakeSecureCredentialStorage()
        val lockoutStore = mutableMapOf<String, Any?>()
        val lockoutManager = AuthLockoutManager(createFakePrefs(lockoutStore))
        val sessionManager = AuthSessionManager(storage, lockoutManager)

        val pastUnlockAt = System.currentTimeMillis() - 1000L
        lockoutStore["failed_attempts"] = 5
        lockoutStore["lockout_timestamp"] = pastUnlockAt
        sessionManager.onLockedOut("11411188", pastUnlockAt)

        assertTrue(sessionManager.refreshLockoutStateIfExpired())
        assertEquals(SessionState.LoggedOut, sessionManager.sessionState.value)
        assertFalse(sessionManager.isAuthenticated())
    }
}
