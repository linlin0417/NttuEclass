package tw.edu.irika.nttueclass.notification

import tw.edu.irika.nttueclass.data.local.preferences.NotificationPreferences
import java.time.LocalTime

object QuietHoursEvaluator {

    /**
     * 判斷目前時間是否落在勿擾時段內（含開始時間、不含結束時間）。
     * - 勿擾關閉時固定回傳 false。
     * - 開始時間 == 結束時間時回傳 false。
     * - 同日區間（如 13:00–15:00）：now >= start && now < end。
     * - 跨日區間（如 23:00–07:00）：now >= start || now < end。
     */
    fun isQuietNow(
        prefs: NotificationPreferences,
        now: LocalTime = LocalTime.now()
    ): Boolean {
        if (!prefs.quietHoursEnabled) return false

        val start = LocalTime.of(
            prefs.quietStartHour.coerceIn(0, 23),
            prefs.quietStartMinute.coerceIn(0, 59)
        )
        val end = LocalTime.of(
            prefs.quietEndHour.coerceIn(0, 23),
            prefs.quietEndMinute.coerceIn(0, 59)
        )

        if (start == end) return false

        return if (start.isBefore(end)) {
            !now.isBefore(start) && now.isBefore(end)
        } else {
            !now.isBefore(start) || now.isBefore(end)
        }
    }
}
