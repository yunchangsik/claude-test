package com.example.parkauto

import android.content.Context

/**
 * 설정/상태 저장.
 *
 * 세대 키(core 16바이트)는 마이타운이 광고/스캔에 쓰는 고정값.
 * - 광고 payload = 05 + core(16) + 40(주차) + seq
 * - 스캔 필터   = 06 + core(16)              (비콘 응답 매칭용)
 * frida로 확인된 기본 core = 2fa75316976dbda5d84849d04721b1a0
 * (세대마다 다름 → 다른 집은 각자 frida 값으로 교체)
 */
object Prefs {
    private const val NAME = "parkauto"
    private const val KEY_CORE = "core_hex"       // 16바이트 세대 키 (hex 32자)
    private const val KEY_SEQ = "seq"             // 광고 시퀀스 (0~255 순환)
    private const val KEY_DURATION = "duration_ms"

    // 마지막 등록 결과
    private const val KEY_LAST_LOC = "last_loc"    // 예: "B2-39"
    private const val KEY_LAST_LOW = "last_low"    // 예: "지하2층"
    private const val KEY_LAST_PLACE = "last_place" // 예: "39"
    private const val KEY_LAST_TIME = "last_time"  // epoch millis

    // 위젯 외관
    private const val KEY_W_BG = "w_bg"
    private const val KEY_W_TEXT = "w_text"

    private const val DEFAULT_CORE = "00000000000000000000000000000000"
    private const val DEFAULT_DURATION = 5000
    private val DEFAULT_W_BG = 0xFF2E86A8.toInt()   // 블루
    private val DEFAULT_W_TEXT = 0xFFFFFFFF.toInt() // 흰색

    private fun p(c: Context) = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun getCore(c: Context): String {
        val v = p(c).getString(KEY_CORE, null)
        if (!v.isNullOrBlank()) return v
        // 구버전 prefix("05"+core+"40")가 저장돼 있으면 core만 추출
        val old = p(c).getString("prefix", null)
        if (old != null && old.length >= 36) {
            val core = old.substring(2, 34)
            setCore(c, core)
            return core
        }
        return DEFAULT_CORE
    }

    fun setCore(c: Context, v: String) {
        val clean = v.trim().replace(" ", "").lowercase()
        if (clean.length == 32) p(c).edit().putString(KEY_CORE, clean).apply()
    }

    fun getSeq(c: Context): Int = p(c).getInt(KEY_SEQ, 0)
    fun nextSeq(c: Context): Int {
        val next = (getSeq(c) + 1) and 0xFF
        p(c).edit().putInt(KEY_SEQ, next).apply()
        return next
    }

    fun getDuration(c: Context): Int = p(c).getInt(KEY_DURATION, DEFAULT_DURATION)
    fun setDuration(c: Context, v: Int) = p(c).edit().putInt(KEY_DURATION, v).apply()

    fun saveResult(c: Context, loc: String, low: String, place: String, timeMs: Long) {
        p(c).edit()
            .putString(KEY_LAST_LOC, loc)
            .putString(KEY_LAST_LOW, low)
            .putString(KEY_LAST_PLACE, place)
            .putLong(KEY_LAST_TIME, timeMs)
            .apply()
    }

    fun getLastLoc(c: Context): String = p(c).getString(KEY_LAST_LOC, "") ?: ""
    fun getLastLow(c: Context): String = p(c).getString(KEY_LAST_LOW, "") ?: ""
    fun getLastPlace(c: Context): String = p(c).getString(KEY_LAST_PLACE, "") ?: ""
    fun getLastTime(c: Context): Long = p(c).getLong(KEY_LAST_TIME, 0L)

    // 위젯 배경/글자색 (ARGB Int, 배경 0 = 투명)
    fun getWidgetBg(c: Context): Int = p(c).getInt(KEY_W_BG, DEFAULT_W_BG)
    fun setWidgetBg(c: Context, v: Int) = p(c).edit().putInt(KEY_W_BG, v).apply()
    fun getWidgetText(c: Context): Int = p(c).getInt(KEY_W_TEXT, DEFAULT_W_TEXT)
    fun setWidgetText(c: Context, v: Int) = p(c).edit().putInt(KEY_W_TEXT, v).apply()
}
