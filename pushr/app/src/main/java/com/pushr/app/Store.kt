package com.pushr.app

import android.content.Context
import java.time.LocalDate

/** The little the native side needs; workout history itself lives in the web view's storage. */
object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("pushr", Context.MODE_PRIVATE)

    /** The web UI reports today's total here so the reminder text is correct. */
    fun setToday(c: Context, n: Int) {
        prefs(c).edit()
            .putString("today_date", LocalDate.now().toString())
            .putInt("today_total", n)
            .apply()
    }

    fun todayTotal(c: Context): Int {
        val p = prefs(c)
        return if (p.getString("today_date", "") == LocalDate.now().toString()) p.getInt("today_total", 0) else 0
    }

    /** Hour of day for the daily reminder, or -1 when it is off. */
    fun reminderHour(c: Context): Int = prefs(c).getInt("reminder_hour", -1)

    fun setReminderHour(c: Context, hour: Int) {
        prefs(c).edit().putInt("reminder_hour", hour).apply()
    }
}
