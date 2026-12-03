package com.example.parkauto

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 저장 시각 표기: 오늘 HH:mm / 어제 HH:mm / M.d. HH:mm */
object DateUtil {
    fun label(t: Long): String {
        if (t <= 0L) return ""
        val hm = SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(t))
        return when (daysBetween(t, System.currentTimeMillis())) {
            0L -> "오늘 $hm"
            1L -> "어제 $hm"
            else -> SimpleDateFormat("M.d. HH:mm", Locale.KOREA).format(Date(t))
        }
    }

    private fun midnight(t: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = t
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun daysBetween(from: Long, to: Long): Long =
        (midnight(to) - midnight(from)) / 86_400_000L
}
