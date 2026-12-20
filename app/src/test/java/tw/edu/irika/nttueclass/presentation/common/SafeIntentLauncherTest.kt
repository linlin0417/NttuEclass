package tw.edu.irika.nttueclass.presentation.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SafeIntentLauncherTest {

    @Test
    fun testValidAbsoluteHttpAndHttpsUrls() {
        assertEquals(
            "https://eclass.nttu.edu.tw/course/123",
            resolveAndValidateHttpUrl("https://eclass.nttu.edu.tw/course/123")
        )
        assertEquals(
            "http://infosys.nttu.edu.tw/",
            resolveAndValidateHttpUrl("  http://infosys.nttu.edu.tw/  ")
        )
    }

    @Test
    fun testRelativeAndProtocolRelativeUrlsResolveAgainstBase() {
        assertEquals(
            "https://eclass.nttu.edu.tw/sys/read_attach/abc",
            resolveAndValidateHttpUrl("/sys/read_attach/abc")
        )
        assertEquals(
            "https://eclass.nttu.edu.tw/bulletin/123",
            resolveAndValidateHttpUrl("bulletin/123", baseUrl = "https://eclass.nttu.edu.tw/")
        )
        assertEquals(
            "https://cdn.example.com/file.pdf",
            resolveAndValidateHttpUrl("//cdn.example.com/file.pdf")
        )
    }

    @Test
    fun testRejectsBlankAndUnsafeSchemes() {
        assertNull(resolveAndValidateHttpUrl(""))
        assertNull(resolveAndValidateHttpUrl("   "))
        assertNull(resolveAndValidateHttpUrl("javascript:alert(1)"))
        assertNull(resolveAndValidateHttpUrl("file:///etc/passwd"))
        assertNull(resolveAndValidateHttpUrl("intent://scan/#Intent;end"))
        assertNull(resolveAndValidateHttpUrl("data:text/html,<h1>hi</h1>"))
        assertNull(resolveAndValidateHttpUrl("tel:089123456"))
        assertNull(resolveAndValidateHttpUrl("https://"))
    }
}
