package com.example.parkauto

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity

/**
 * 갤럭시 루틴/위젯이 여는 무음 트리거.
 * UI 없이 ParkService(광고+스캔)만 띄우고 바로 종료.
 */
class TriggerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val i = Intent(this, ParkService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
        finish()
    }
}
