package com.ghostrun.probe

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.OnNmeaMessageListener
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 独立真机验证探针：以普通应用身份读取定位 / isMock / GNSS / NMEA / 步频 / 罗盘 / Wi-Fi / 基站。
 * 把 `com.ghostrun.probe` 勾进 GhostRun LSPosed 作用域后，一屏即可核验所有注入链路。
 */
class ProbeActivity : Activity(), LocationListener, SensorEventListener {

    private lateinit var outputView: TextView
    private lateinit var lm: LocationManager
    private lateinit var sm: SensorManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var lastGps: Location? = null
    private var lastNet: Location? = null
    private var satCount: Int = 0
    private var satUsed: Int = 0
    private var lastNmea: String = "-"
    private var stepCounter: Float = 0f
    private var azimuthDeg: Float = 0f
    // 分别记录两类监听是否已注册：首次启动时没权限，定位订阅要等授权回调再补，
    // 而传感器不依赖权限，重复注册会收到多份回调。
    private var locationRegistered = false
    private var sensorsRegistered = false

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            satCount = status.satelliteCount
            var used = 0
            for (i in 0 until satCount) {
                if (status.usedInFix(i)) used++
            }
            satUsed = used
            render()
        }
    }

    private val nmeaListener = OnNmeaMessageListener { message, _ ->
        lastNmea = message.trim()
        render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        val btn = Button(this).apply {
            text = "刷新并请求权限"
            // 按钮文案承诺了「请求权限」，以前只重新读取；补齐缺失权限的申请。
            setOnClickListener {
                if (requestNeededPermissions()) startProbing()
            }
        }
        outputView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 13f
        }
        root.addView(btn)
        root.addView(ScrollView(this).apply { addView(outputView) })
        setContentView(root)

        requestNeededPermissions()
        startProbing()
    }

    /** 申请缺失权限；返回 true 表示当前已无缺失、可以直接开始探测。 */
    private fun requestNeededPermissions(): Boolean {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            perms.add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        val missing = perms.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 100)
            return false
        }
        return true
    }

    /** 首次授权完成后再订阅定位：此前 startProbing 会因无权限跳过，界面一直停在 null。 */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100) startProbing()
    }

    @SuppressLint("MissingPermission")
    private fun startProbing() {
        if (!locationRegistered &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                lastGps = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                lastNet = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
                lm.registerGnssStatusCallback(gnssCallback, mainHandler)
                lm.addNmeaListener(nmeaListener, mainHandler)
            }.onSuccess { locationRegistered = true }
        }
        if (!sensorsRegistered) {
            sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let {
                sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
            sm.getDefaultSensor(Sensor.TYPE_ORIENTATION)?.let {
                @Suppress("DEPRECATION")
                sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            }
            sensorsRegistered = true
        }
        render()
    }

    override fun onDestroy() {
        runCatching { lm.removeUpdates(this) }
        runCatching { lm.unregisterGnssStatusCallback(gnssCallback) }
        runCatching { lm.removeNmeaListener(nmeaListener) }
        runCatching { sm.unregisterListener(this) }
        super.onDestroy()
    }

    override fun onLocationChanged(location: Location) {
        if (location.provider == LocationManager.GPS_PROVIDER) lastGps = location
        if (location.provider == LocationManager.NETWORK_PROVIDER) lastNet = location
        render()
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> stepCounter = event.values.firstOrNull() ?: stepCounter
            @Suppress("DEPRECATION")
            Sensor.TYPE_ORIENTATION -> azimuthDeg = event.values.firstOrNull() ?: azimuthDeg
        }
        render()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    @SuppressLint("MissingPermission")
    private fun render() {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val wifiCount = runCatching {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                @Suppress("DEPRECATION")
                wm?.scanResults?.size ?: -1
            } else -1
        }.getOrDefault(-1)
        val cellCount = runCatching {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                tm?.allCellInfo?.size ?: -1
            } else -1
        }.getOrDefault(-1)

        fun fmtLoc(loc: Location?): String {
            if (loc == null) return "null"
            val mock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) loc.isMock else @Suppress("DEPRECATION") loc.isFromMockProvider
            return "%.6f, %.6f | acc=%.1fm spd=%.2fm/s brg=%.1f° alt=%.1fm | isMock=%s".format(
                loc.latitude, loc.longitude, loc.accuracy, loc.speed, loc.bearing, loc.altitude, mock,
            )
        }

        outputView.text = buildString {
            appendLine("=== GhostRun Probe ===")
            appendLine("GPS : ${fmtLoc(lastGps)}")
            appendLine("NET : ${fmtLoc(lastNet)}")
            appendLine("GNSS: visible=$satCount used=$satUsed")
            appendLine("NMEA: $lastNmea")
            appendLine("STEP: $stepCounter | COMPASS: %.1f°".format(azimuthDeg))
            appendLine("WIFI: enabled=${wm?.isWifiEnabled} scanCount=$wifiCount")
            appendLine("CELL: count=$cellCount")
        }
    }
}
