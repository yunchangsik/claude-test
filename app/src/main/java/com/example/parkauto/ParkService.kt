package com.example.parkauto

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.IBinder
import android.widget.Toast

/**
 * 마이타운 ParkingActivity 재현 — 광고 + 스캔을 "동시에" 수행.
 *
 *  ① 광고 송출 : companyId=861(0x35D), payload = 05 + core(16) + 40 + seq
 *  ② 동시 스캔 : 필터 = 06 + core(16) (mask 0xFF×17)
 *  ③ 비콘 응답 수신 : md[0]==6, len 18~23 → md[17]=층, md[18..]=위치ASCII
 *  ④ 파싱해서 저장 + 위젯 갱신 + 토스트
 *
 * 포그라운드 서비스라서 TriggerActivity가 끝나도 5초 스캔이 유지됨(갤럭시 루틴 대응).
 */
class ParkService : Service() {

    companion object {
        const val ACTION_RESULT = "com.example.parkauto.RESULT"
        const val EXTRA_OK = "ok"
        const val EXTRA_MSG = "msg"
        const val EXTRA_LOC = "loc"
        const val EXTRA_CAPTURE = "capture"   // 키 캡처 모드(05 방송 수신)
        const val EXTRA_CORE = "core"     // 감지된 세대키(hex)
        const val EXTRA_RAW = "raw"       // 분석용 원시 hex(리모컨 등)
        private const val COMPANY_ID = 0x035D       // 861
        private const val CH_ID = "park_fg"
    }

    private var capture = false

    private val handler = Handler(Looper.getMainLooper())
    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanner: BluetoothLeScanner? = null
    private var advCb: AdvertiseCallback? = null
    private var scanCb: ScanCallback? = null
    private var done = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        capture = intent?.getBooleanExtra(EXTRA_CAPTURE, false) ?: false
        startForegroundSafe()
        start()
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun start() {
        val mgr = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = mgr?.adapter
        if (adapter == null || !adapter.isEnabled) {
            finishResult(false, "블루투스가 꺼져 있습니다", "")
            return
        }
        advertiser = adapter.bluetoothLeAdvertiser
        scanner = adapter.bluetoothLeScanner
        if (advertiser == null || scanner == null) {
            finishResult(false, "이 폰은 BLE 광고/스캔 미지원", "")
            return
        }

        // 캡처 모드는 키가 없어도 됨(다른 폰 방송에서 키를 뽑는 중)
        val core = try { hex(Prefs.getCore(this)) } catch (e: Exception) { ByteArray(0) }
        if (!capture && core.size != 16) {
            finishResult(false, "세대 키는 16바이트여야 함", ""); return
        }

        // 캡처는 다른 폰에서 마이타운 누를 시간을 주려고 길게 스캔
        val durationMs = if (capture) 30000L
                         else Prefs.getDuration(this).toLong().coerceIn(1000L, 15000L)

        // ---- ① 광고 payload = 05 + core + 40 + seq (캡처 모드는 광고 안 함) ----
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(false)
            .setTimeout(0)
            .build()
        val advData: AdvertiseData? = if (capture) null else {
            val seq = Prefs.nextSeq(this)
            val advPayload = ByteArray(19)
            advPayload[0] = 0x05
            System.arraycopy(core, 0, advPayload, 1, 16)
            advPayload[17] = 0x40            // EVENT_FLAG_PARKING
            advPayload[18] = seq.toByte()
            AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addManufacturerData(COMPANY_ID, advPayload)
                .build()
        }

        // ---- ② 스캔 필터 ----
        // 일반: 06 + core (내 비콘 응답만)
        // 캡처: companyId만 (다른 폰 마이타운의 05 방송을 받아 키를 읽음)
        val filter = if (capture) {
            ScanFilter.Builder().setManufacturerData(COMPANY_ID, ByteArray(0)).build()
        } else {
            val filterData = ByteArray(17)
            filterData[0] = 0x06
            System.arraycopy(core, 0, filterData, 1, 16)
            val mask = ByteArray(17) { 0xFF.toByte() }
            ScanFilter.Builder().setManufacturerData(COMPANY_ID, filterData, mask).build()
        }
        val scanSettings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            .setReportDelay(0L)
            .build()

        // ---- 스캔 콜백 ----
        scanCb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                if (done) return
                val md = result?.scanRecord?.getManufacturerSpecificData(COMPANY_ID) ?: return
                if (capture) {
                    // 캡처: KYS(861) 신호면 형식 상관없이 처리(앱=05 추출 / 그 외=원시 표시)
                    if (md.isNotEmpty()) handleResponse(md)
                } else {
                    // 일반: 비콘 응답(06)
                    if (md.size >= 18 && md[0].toInt() == 6) handleResponse(md)
                }
            }
            override fun onScanFailed(errorCode: Int) {
                finishResult(false, "스캔 실패 code=$errorCode", "")
            }
        }

        // ---- 광고 콜백 ----
        advCb = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) {
                // 광고 실패해도 스캔은 계속 (일부 폰은 동시 제약)
            }
        }

        try {
            if (advData != null) advertiser?.startAdvertising(settings, advData, advCb)
            scanner?.startScan(listOf(filter), scanSettings, scanCb)
        } catch (e: SecurityException) {
            finishResult(false, "블루투스 권한 필요 (스캔/광고)", ""); return
        } catch (e: Exception) {
            finishResult(false, "시작 오류: ${e.message}", ""); return
        }

        // 타임아웃 → 실패
        handler.postDelayed({
            if (!done) finishResult(
                false,
                if (capture) "키 방송을 못 받음 — 다른 기기에서 주차위치 등록 버튼을 누르세요"
                else "주변에서 주차 비콘 응답을 못 받음",
                ""
            )
        }, durationMs)
    }

        private fun hexOf(b: ByteArray) = b.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    private fun handleResponse(md: ByteArray) {
        // ---- 캡처 모드 ----
        if (capture) {
            if (md[0].toInt() == 5 && md.size >= 17) {
                // 앱(마이타운) 형식: 가운데 16바이트 = 세대키
                val core = buildString { for (i in 1..16) append("%02x".format(md[i].toInt() and 0xFF)) }
                Prefs.setCore(this, core)
                finishResult(true, "내 키 감지됨", "", core)
            } else {
                // 다른 형식(리모컨 등) — 분석용 원시 hex 표시
                finishRaw(hexOf(md))
            }
            return
        }

        // ---- 일반(비콘 06 응답) ----
        val detectedCore = buildString { for (i in 1..16) append("%02x".format(md[i].toInt() and 0xFF)) }

        // 위치(층/구역) — 응답에 위치 바이트가 있을 때만
        var loc = ""
        var low = ""
        var placeStr = ""
        if (md.size >= 18) {
            val floor = md[17].toInt()
            val sb = StringBuilder()
            for (i in 18 until md.size) sb.append((md[i].toInt() and 0xFF).toChar())
            placeStr = sb.toString().trim()
            val shortFloor: String
            when {
                floor < 0 -> { low = "지하${-floor}층"; shortFloor = "B${-floor}" }
                floor == 0 -> { low = "지상"; shortFloor = "" }
                else -> { low = "지상${floor}층"; shortFloor = "${floor}F" }
            }
            loc = if (shortFloor.isNotEmpty() && placeStr.isNotEmpty()) "$shortFloor-$placeStr"
                  else (shortFloor + placeStr).ifEmpty { placeStr }
        }

        if (loc.isEmpty()) return  // 위치 없는 응답은 무시
        Prefs.saveResult(this, loc, low, placeStr, System.currentTimeMillis())
        ParkWidget.updateAll(this)
        finishResult(true, "주차위치 등록: $loc", loc)
    }

    @SuppressLint("MissingPermission")
    private fun finishRaw(hex: String) {
        if (done) return
        done = true
        handler.removeCallbacksAndMessages(null)
        try { advertiser?.stopAdvertising(advCb) } catch (_: Exception) {}
        try { scanner?.stopScan(scanCb) } catch (_: Exception) {}
        sendBroadcast(Intent(ACTION_RESULT).apply {
            setPackage(packageName)
            putExtra(EXTRA_OK, true)
            putExtra(EXTRA_MSG, "KYS 원시 신호 수신")
            putExtra(EXTRA_RAW, hex)
        })
        stopForegroundCompat()
        stopSelf()
    }

    @SuppressLint("MissingPermission")
    private fun finishResult(ok: Boolean, msg: String, loc: String, core: String = "") {
        if (done) return
        done = true
        handler.removeCallbacksAndMessages(null)
        try { advertiser?.stopAdvertising(advCb) } catch (_: Exception) {}
        try { scanner?.stopScan(scanCb) } catch (_: Exception) {}

        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        sendBroadcast(Intent(ACTION_RESULT).apply {
            setPackage(packageName)
            putExtra(EXTRA_OK, ok)
            putExtra(EXTRA_MSG, msg)
            putExtra(EXTRA_LOC, loc)
            putExtra(EXTRA_CORE, core)
        })

        stopForegroundCompat()
        stopSelf()
    }

    // ---- 포그라운드 서비스 보일러플레이트 ----
    private fun startForegroundSafe() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CH_ID, "주차등록", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val noti: Notification =
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                Notification.Builder(this, CH_ID)
            else
                @Suppress("DEPRECATION") Notification.Builder(this))
                .setContentTitle("주차위치 등록 중…")
                .setContentText("주변 비콘을 찾는 중")
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                1, noti,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(1, noti)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION") stopForeground(true)
        }
    }

    private fun hex(s: String): ByteArray {
        val c = s.trim().replace(" ", "").replace("0x", "")
        return ByteArray(c.length / 2) { c.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}
