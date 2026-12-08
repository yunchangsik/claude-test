package com.example.parkauto

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * 홈 위젯 (2×1) — 주차위치만 크게 + 하단 저장시각(오늘/어제/날짜).
 * 탭하면 즉시 재등록.
 */
class ParkWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, mgr, id)
    }

    // 날짜/시간 변경 시 "오늘/어제" 표기 갱신
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> updateAll(context)
        }
    }

    companion object {
        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(
                android.content.ComponentName(context, ParkWidget::class.java)
            )
            for (id in ids) render(context, mgr, id)
        }

        private fun render(context: Context, mgr: AppWidgetManager, id: Int) {
            val loc = Prefs.getLastLoc(context).ifEmpty { "-" }
            val rv = RemoteViews(context.packageName, R.layout.widget_park)

            rv.setTextViewText(R.id.widgetLoc, loc)
            rv.setTextViewText(R.id.widgetTime, DateUtil.label(Prefs.getLastTime(context)))
            rv.setInt(R.id.widgetRoot, "setBackgroundResource", R.drawable.wbg_blue)

            // 탭 → 화면 없이 바로 저장 서비스 실행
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
