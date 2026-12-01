package com.example.parkauto

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 홈 화면 위젯 — P 아이콘 + 마지막 주차위치 + 갱신시각.
 * 둥근 배경(색상/투명/글래스 선택) · 탭하면 즉시 재등록.
 */
class ParkWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, mgr, id)
    }

    companion object {
        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(
                android.content.ComponentName(context, ParkWidget::class.java)
            )
            for (id in ids) render(context, mgr, id)
        }

        // 저장된 배경색(ARGB Int) → 둥근 배경 drawable
        private fun bgRes(argb: Int): Int = when (argb) {
            0xFF2E86A8.toInt() -> R.drawable.wbg_blue
            0xFFEE7E95.toInt() -> R.drawable.wbg_pink
            0xFF1E2A3A.toInt() -> R.drawable.wbg_navy
            0xFF000000.toInt() -> R.drawable.wbg_black
            0xFFFFFFFF.toInt() -> R.drawable.wbg_white
            0x00000000 -> R.drawable.wbg_transparent
            0x66FFFFFF -> R.drawable.wbg_glass
            else -> R.drawable.wbg_blue
        }

        private fun render(context: Context, mgr: AppWidgetManager, id: Int) {
            val loc = Prefs.getLastLoc(context).ifEmpty { "-" }
            val time = Prefs.getLastTime(context)
            // 글자색은 배경에 따라 자동: 흰색·투명(·글래스) → 검정, 그 외 → 흰색
            val bg = Prefs.getWidgetBg(context)
            val lightBg = bg == 0xFFFFFFFF.toInt() || (bg ushr 24) == 0 || bg == 0x66FFFFFF
            val textColor = if (lightBg) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
            val rv = RemoteViews(context.packageName, R.layout.widget_park)

            rv.setTextViewText(R.id.widgetLoc, loc)
            rv.setTextViewText(
                R.id.widgetTime,
                if (time > 0) SimpleDateFormat("MM.dd HH:mm", Locale.KOREA).format(Date(time)) else ""
            )
            // 둥근 배경 + 색상
            rv.setInt(R.id.widgetRoot, "setBackgroundResource", bgRes(bg))
            // 글자색 + 아이콘 색 통일
            rv.setTextColor(R.id.widgetLoc, textColor)
            rv.setTextColor(R.id.widgetTime, (0xB0 shl 24) or (textColor and 0xFFFFFF))
            rv.setInt(R.id.widgetIcon, "setColorFilter", textColor)

            // 탭 → 화면 없이 바로 저장 서비스 실행 (앱이 열리지 않음)
            val intent = Intent(context, ParkService::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pi = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O)
                PendingIntent.getForegroundService(context, 0, intent, flags)
            else
                PendingIntent.getService(context, 0, intent, flags)
            rv.setOnClickPendingIntent(R.id.widgetRoot, pi)

            mgr.updateAppWidget(id, rv)
        }
    }
}
