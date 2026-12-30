package com.clipcaptions.app

import android.content.Context
import java.time.LocalDate

/** How many days running you've practised, kept in the app's settings. */
object StreakStore {

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun today() = LocalDate.now().toEpochDay()

    private fun read(context: Context) = prefs(context).let {
        Learn.Streak(it.getInt("streak_days", 0), it.getLong("streak_last_day", 0L), it.getInt("streak_today", 0))
    }

    fun now(context: Context): Learn.Streak = Learn.current(read(context), today())

    fun record(context: Context) {
        val next = Learn.practised(read(context), today())
        prefs(context).edit()
            .putInt("streak_days", next.days)
            .putLong("streak_last_day", next.lastDay)
            .putInt("streak_today", next.today)
            .apply()
    }
}
