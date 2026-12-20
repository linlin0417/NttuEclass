package tw.edu.irika.nttueclass.notification

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.edu.irika.nttueclass.data.local.preferences.NotificationPreferences
import java.time.LocalTime

class QuietHoursEvaluatorTest {

    @Test
    fun disabledQuietHoursAlwaysReturnsFalse() {
        val prefs = NotificationPreferences(
            quietHoursEnabled = false,
            quietStartHour = 0,
            quietStartMinute = 0,
            quietEndHour = 23,
            quietEndMinute = 59
        )

        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(2, 0)))
        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(12, 0)))
        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(23, 30)))
    }

    @Test
    fun sameDayWindowChecksInclusiveStartAndExclusiveEnd() {
        val prefs = NotificationPreferences(
            quietHoursEnabled = true,
            quietStartHour = 13,
            quietStartMinute = 0,
            quietEndHour = 15,
            quietEndMinute = 30
        )

        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(12, 59)))
        assertTrue(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(13, 0)))
        assertTrue(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(14, 15)))
        assertTrue(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(15, 29)))
        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(15, 30)))
        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(20, 0)))
    }

    @Test
    fun overnightWrapWindowHandlesMidnightProperly() {
        val prefs = NotificationPreferences(
            quietHoursEnabled = true,
            quietStartHour = 23,
            quietStartMinute = 0,
            quietEndHour = 7,
            quietEndMinute = 0
        )

        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(22, 59)))
        assertTrue(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(23, 0)))
        assertTrue(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(23, 59)))
        assertTrue(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(0, 0)))
        assertTrue(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(3, 30)))
        assertTrue(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(6, 59)))
        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(7, 0)))
        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(12, 0)))
    }

    @Test
    fun equalStartAndEndReturnsFalse() {
        val prefs = NotificationPreferences(
            quietHoursEnabled = true,
            quietStartHour = 22,
            quietStartMinute = 30,
            quietEndHour = 22,
            quietEndMinute = 30
        )

        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(22, 30)))
        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(23, 0)))
        assertFalse(QuietHoursEvaluator.isQuietNow(prefs, LocalTime.of(10, 0)))
    }
}
