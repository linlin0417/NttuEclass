package tw.edu.irika.nttueclass.data.remote.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthManagerClassificationTest {

    @Test
    fun classifiesSuccessResponse() {
        val body = """{"ret":{"status":"true","msg":[]}}"""
        val res = AuthManager.classifyLoginJsonResponse(body)
        assertEquals(AuthManager.LoginResponseClassification.Success, res)
    }

    @Test
    fun classifiesCaptchaMismatchEvenWhenPolicyWarningMentionsLockout() {
        val body = """
            {
              "ret": {
                "status": "false",
                "msg": [
                  {"msg": "圖形驗證碼錯誤。提醒：連續錯誤 5 次將鎖定 30 分鐘且不提供人工解鎖。"}
                ]
              }
            }
        """.trimIndent()
        val res = AuthManager.classifyLoginJsonResponse(body)
        assertEquals(AuthManager.LoginResponseClassification.CaptchaMismatch, res)
    }

    @Test
    fun classifiesCredentialErrorWithPolicyWarningAsCredentialErrorNotServerLockout() {
        val body = """
            {
              "ret": {
                "status": "false",
                "msg": [
                  {"msg": "帳號或密碼錯誤，連續錯誤5次將鎖定30分鐘，不提供人工解鎖"}
                ]
              }
            }
        """.trimIndent()
        val res = AuthManager.classifyLoginJsonResponse(body)
        assertTrue(res is AuthManager.LoginResponseClassification.CredentialError)
    }

    @Test
    fun classifiesActiveServerLockoutWithExtractedMinutes() {
        val body1 = """{"ret":{"status":"false","msg":[{"msg":"此帳號已鎖定，請於 25 分鐘後再試"}]}}"""
        val res1 = AuthManager.classifyLoginJsonResponse(body1)
        assertTrue(res1 is AuthManager.LoginResponseClassification.ServerLockedOut)
        assertEquals(25L, (res1 as AuthManager.LoginResponseClassification.ServerLockedOut).minutes)

        val body2 = """{"ret":{"status":"false","msg":[{"msg":"帳號已被鎖定 30 分鐘"}]}}"""
        val res2 = AuthManager.classifyLoginJsonResponse(body2)
        assertTrue(res2 is AuthManager.LoginResponseClassification.ServerLockedOut)
        assertEquals(30L, (res2 as AuthManager.LoginResponseClassification.ServerLockedOut).minutes)
    }

    @Test
    fun extractsStringAndStringArrayMessagesAndReturnsNullForNonJson() {
        val stringMsg = """{"ret":{"status":"false","msg":"密碼錯誤"}}"""
        assertTrue(AuthManager.classifyLoginJsonResponse(stringMsg) is AuthManager.LoginResponseClassification.CredentialError)

        val stringArrayMsg = """{"ret":{"status":"false","msg":["<b>驗證碼錯誤</b>"]}}"""
        assertEquals(
            AuthManager.LoginResponseClassification.CaptchaMismatch,
            AuthManager.classifyLoginJsonResponse(stringArrayMsg)
        )

        assertNull(AuthManager.classifyLoginJsonResponse("<html><body>hello</body></html>"))
    }
}
