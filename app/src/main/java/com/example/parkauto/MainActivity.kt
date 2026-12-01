package com.example.parkauto

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.*

private enum class Stat { NONE, SCANNING, SUCCESS, FAIL }

class MainActivity : ComponentActivity() {

    private val lastLoc = mutableStateOf("")
    private val lastTime = mutableStateOf(0L)
    private val stat = mutableStateOf(Stat.NONE)
    private val statTitle = mutableStateOf("")
    private val statSub = mutableStateOf("")
    private val coreState = mutableStateOf("")

    private val resultReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            val ok = i?.getBooleanExtra(ParkService.EXTRA_OK, false) ?: false
            val msg = i?.getStringExtra(ParkService.EXTRA_MSG) ?: ""
            val detectedCore = i?.getStringExtra(ParkService.EXTRA_CORE) ?: ""
            if (ok) {
                stat.value = Stat.SUCCESS
                if (detectedCore.isNotEmpty()) {
                    // 진단 모드: 감지된 키 반영
                    coreState.value = detectedCore
                    statTitle.value = "비콘 키 감지 — 저장됨"
                    statSub.value = detectedCore
                } else {
                    statTitle.value = "위치가 저장되었습니다"
                    statSub.value = i?.getStringExtra(ParkService.EXTRA_LOC) ?: ""
                }
            } else {
                stat.value = Stat.FAIL
                statTitle.value = msg.ifEmpty { "주차 비콘 응답을 받지 못했어요" }
                statSub.value = if (msg.contains("비콘")) "비콘이 설치된 구역이 아닌 것 같습니다." else ""
            }
            refresh()
        }
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        coreState.value = Prefs.getCore(this)
        requestPerms()
        setContent { UI() }
    }

    override fun onResume() {
        super.onResume()
        val f = IntentFilter(ParkService.ACTION_RESULT)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(resultReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(resultReceiver, f)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(resultReceiver) } catch (_: Exception) {}
    }

    private fun refresh() {
        lastLoc.value = Prefs.getLastLoc(this)
        lastTime.value = Prefs.getLastTime(this)
    }

    private fun requestPerms() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms += Manifest.permission.BLUETOOTH_ADVERTISE
            perms += Manifest.permission.BLUETOOTH_SCAN
            perms += Manifest.permission.BLUETOOTH_CONNECT
        } else perms += Manifest.permission.ACCESS_FINE_LOCATION
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        permLauncher.launch(perms.toTypedArray())
    }

    private fun register(diag: Boolean = false) {
        stat.value = Stat.SCANNING
        statTitle.value = if (diag) "비콘 키를 찾는 중" else "주차 비콘을 찾는 중"
        statSub.value = "잠시만 기다려 주세요"
        val i = Intent(this, ParkService::class.java).putExtra(ParkService.EXTRA_DIAG, diag)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
    }

    private fun copyCore(core: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("core", core))
        Toast.makeText(this, "세대 키를 복사했어요", Toast.LENGTH_SHORT).show()
    }

    // ---- palette ----
    private val cBg = Color(0xFFE9F3F5)      // 밝은 틸 배경
    private val cCard = Color(0xFFFFFFFF)
    private val cAccent = Color(0xFF2E86A8)    // 강조(틸 블루)
    private val cNavy = Color(0xFF17324B)    // 진한 네이비
    private val cDark = Color(0xFF17324B)
    private val cGray = Color(0xFF6E8894)
    private val cTint = Color(0xFFDBEFF3)    // 아이콘 배경

    @Composable
    fun UI() {
        val loc by lastLoc
        val time by lastTime
        val sKind by stat
        val sTitle by statTitle
        val sSub by statSub
        val core by coreState
        var wBg by remember { mutableStateOf(Prefs.getWidgetBg(this)) }
        var showSettings by remember { mutableStateOf(true) }

        Surface(Modifier.fillMaxSize(), color = cBg) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // ===== 헤더 =====
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_pin), null, tint = cNavy,
                        modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("주차 위치 저장", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = cDark)
                    Spacer(Modifier.weight(1f))
                    Icon(painterResource(R.drawable.ic_gear), "설정 접기", tint = Color(0xFF4E7384),
                        modifier = Modifier.size(24.dp).clip(CircleShape)
                            .clickable { showSettings = !showSettings }.padding(1.dp))
                }

                // ===== 위치 카드 (일러스트 + 위치) =====
                Box(
                    Modifier.fillMaxWidth()
                        .card3d(RoundedCornerShape(24.dp), 10.dp, Color(0xFFE4F3F5), Color(0xFFC3E2E9))
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.illust_park), null,
                            modifier = Modifier.width(132.dp).height(97.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (loc.isNotEmpty()) loc else "-",
                                fontSize = 42.sp, fontWeight = FontWeight.Bold, color = cNavy,
                                maxLines = 1, softWrap = false)
                            if (time > 0) {
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(painterResource(R.drawable.ic_clock), null, tint = cGray,
                                        modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(Date(time)),
                                        fontSize = 14.sp, color = cGray)
                                }
                            }
                        }
                    }
                }

                // ===== 저장 버튼 =====
                Box(
                    Modifier.fillMaxWidth().height(60.dp)
                        .shadow(12.dp, RoundedCornerShape(30.dp), ambientColor = cNavy, spotColor = cNavy)
                        .clip(RoundedCornerShape(30.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF2B5E86), Color(0xFF17324E))))
                        .clickable { register() },
                    contentAlignment = Alignment.Center
                ) {
                    // 상단 광택 (입체감)
                    Box(Modifier.matchParentSize().background(
                        Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x00FFFFFF), Color(0x22000000)))))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_save), null, tint = Color.White,
                            modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("위치 저장", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    Icon(painterResource(R.drawable.ic_chevron), null, tint = Color(0xFF9FC0D4),
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 20.dp).size(20.dp))
                }

                // ===== 상태 카드 =====
                AnimatedVisibility(visible = sKind != Stat.NONE) { StatusCard(sKind, sTitle, sSub) }

                // ===== 설정 헤더 =====
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Box(Modifier.width(4.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(cAccent))
                    Spacer(Modifier.width(10.dp))
                    Text("설정", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = cDark)
                }

                AnimatedVisibility(visible = showSettings) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        // --- 세대 키 ---
                        SettingCard(iconRes = R.drawable.ic_chip, title = "세대 키",
                            subtitle = "(Core 16바이트, hex 32자)") {
                            val valid = core.trim().length == 32 &&
                                core.trim().all { it in "0123456789abcdefABCDEF" }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = core,
                                    onValueChange = { coreState.value = it.trim(); Prefs.setCore(this@MainActivity, it.trim()) },
                                    singleLine = true, isError = core.isNotEmpty() && !valid,
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                                    supportingText = {
                                        if (core.isNotEmpty() && !valid)
                                            Text("32자리 Hex가 필요해요", fontSize = 11.sp)
                                    },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = cDark, unfocusedTextColor = cDark,
                                        focusedBorderColor = cAccent, unfocusedBorderColor = Color(0xFFBFD9E0)
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
                                        .background(cTint).clickable { copyCore(core) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(painterResource(R.drawable.ic_copy), "복사", tint = cAccent,
                                        modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            // 비콘 앞에서 눌러 세대키 자동 감지 (느슨한 스캔)
                            Box(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, cAccent, RoundedCornerShape(12.dp))
                                    .clickable { register(diag = true) }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(painterResource(R.drawable.ic_beacon), null, tint = cAccent,
                                        modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("비콘에서 키 자동 감지", color = cAccent,
                                        fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // --- 위젯 배경색 ---
                        SettingCard(iconRes = R.drawable.ic_palette, title = "위젯 배경색") {
                            SwatchRow(
                                listOf("블루" to 0xFF2E86A8.toInt(), "남색" to 0xFF1E2A3A.toInt(),
                                    "검정" to 0xFF000000.toInt(), "흰색" to 0xFFFFFFFF.toInt(),
                                    "투명" to 0x00000000),
                                wBg
                            ) { wBg = it; Prefs.setWidgetBg(this@MainActivity, it); ParkWidget.updateAll(this@MainActivity) }
                        }


                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    @Composable
    private fun StatusCard(kind: Stat, title: String, sub: String) {
        val (bg, iconRes, iconTint, titleColor) = when (kind) {
            Stat.SUCCESS -> Quad(Color(0xFFE2F2EA), R.drawable.ic_check, Color(0xFF2F9E6E), Color(0xFF22704F))
            Stat.SCANNING -> Quad(Color(0xFFDCEEF3), R.drawable.ic_beacon, cAccent, cDark)
            else -> Quad(Color(0xFFE2ECF0), R.drawable.ic_beacon, Color(0xFF4E7384), cDark)
        }
        Box(Modifier.fillMaxWidth()
            .card3d(RoundedCornerShape(18.dp), 4.dp, lerp(bg, Color.White, 0.45f), bg)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(iconRes), null, tint = iconTint, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = titleColor)
                    if (sub.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(sub, fontSize = 13.sp, color = cGray)
                    }
                }
                if (kind == Stat.FAIL)
                    Icon(painterResource(R.drawable.ic_info), null, tint = Color(0xFF8AA6B2),
                        modifier = Modifier.size(22.dp))
            }
        }
    }

    /** 은은한 3D 카드: 네이비 톤 그림자 + 위→아래 그라데이션 + 상단 하이라이트 테두리 */
    private fun Modifier.card3d(shape: Shape, elevation: Dp, top: Color, bottom: Color): Modifier =
        this.shadow(elevation, shape, clip = false,
                ambientColor = Color(0x5517324B), spotColor = Color(0x6617324B))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(1.dp, Brush.verticalGradient(
                listOf(Color(0xE6FFFFFF), Color(0x00FFFFFF), Color(0x1A17324B))), shape)

    private data class Quad(val a: Color, val b: Int, val c: Color, val d: Color)

    @Composable
    private fun SettingCard(
        iconRes: Int? = null, letter: String? = null,
        title: String, subtitle: String? = null, content: @Composable () -> Unit
    ) {
        Box(Modifier.fillMaxWidth()
            .card3d(RoundedCornerShape(20.dp), 7.dp, Color(0xFFFFFFFF), Color(0xFFF2F8FA))) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                        .background(cTint), contentAlignment = Alignment.Center) {
                        if (iconRes != null)
                            Icon(painterResource(iconRes), null, tint = cAccent, modifier = Modifier.size(20.dp))
                        else
                            Text(letter ?: "", color = cAccent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = cDark)
                    if (subtitle != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(subtitle, fontSize = 12.sp, color = cGray)
                    }
                }
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }

    @Composable
    private fun SwatchRow(options: List<Pair<String, Int>>, selected: Int, onPick: (Int) -> Unit) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, argb) in options) {
                val isSel = selected == argb
                val alpha = argb ushr 24
                val light = alpha == 0 || argb == 0xFFFFFFFF.toInt() || argb == 0x66FFFFFF
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPick(argb) }
                        .padding(vertical = 4.dp)) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape)
                            .background(if (alpha == 0) Color.White else Color(argb))
                            .border(BorderStroke(if (isSel) 3.dp else 1.dp,
                                if (isSel) cAccent else Color(0x33000000)), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSel) Icon(painterResource(R.drawable.ic_check), null,
                            tint = if (light) cAccent else Color.White, modifier = Modifier.size(22.dp))
                        else if (alpha == 0) Text("투명", fontSize = 9.sp, color = Color(0xFF9E9E9E))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(name, fontSize = 11.sp,
                        color = if (isSel) cAccent else cGray,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}
