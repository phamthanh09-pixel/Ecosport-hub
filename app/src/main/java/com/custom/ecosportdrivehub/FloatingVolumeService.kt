package com.custom.ecosportdrivehub

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

class FloatingVolumeService : Service(), LocationListener {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingView: LinearLayout
    private lateinit var barParams: WindowManager.LayoutParams
    private lateinit var audioManager: AudioManager

    private lateinit var tvSpeed: TextView
    private lateinit var tvVol: TextView
    private lateinit var btnDimmer: Button

    private var locationManager: LocationManager? = null
    private var dimmerView: View? = null
    private var dimLevel = 0 // 0: Off, 1: Dim 40%, 2: Dim 65%

    private var baseVolume = -1
    private var currentSpeedBoost = 0
    private var lastNonZeroVolume = 5

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        val prefs = getSharedPreferences("ZestechSplitPrefs", Context.MODE_PRIVATE)
        baseVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        floatingView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#E616191F"))
            setPadding(10, 5, 10, 5)
            gravity = Gravity.CENTER_VERTICAL
        }

        // 1. Tay nắm kéo thả vị trí thanh nổi (⋮⋮)
        val tvDrag = TextView(this).apply {
            text = "⋮⋮"
            setTextColor(Color.parseColor("#8E9BAE"))
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(8, 6, 12, 6)
        }

        // 2. Đồng hồ tốc độ GPS (km/h) - cũng có thể chạm kéo
        tvSpeed = TextView(this).apply {
            text = "0 km/h"
            setTextColor(Color.parseColor("#F59E0B"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(6, 4, 12, 4)
        }

        // 3. Nút giảm âm lượng (VOL -)
        val btnDown = Button(this).apply {
            text = "VOL -"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2C323D"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            minimumWidth = 0
            minWidth = 0
            setPadding(14, 4, 14, 4)
            setOnClickListener {
                adjustManualVolume(-1)
            }
        }

        // 4. Hiển thị % âm lượng (Chạm để MUTE / UNMUTE nhanh)
        tvVol = TextView(this).apply {
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(12, 4, 12, 4)
            setOnClickListener {
                val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (cur > 0) {
                    lastNonZeroVolume = cur
                    baseVolume = 0
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                } else {
                    baseVolume = lastNonZeroVolume
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, lastNonZeroVolume, 0)
                }
                updateVolDisplay()
            }
        }

        // 5. Nút tăng âm lượng (VOL +)
        val btnUp = Button(this).apply {
            text = "VOL +"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2C323D"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            minimumWidth = 0
            minWidth = 0
            setPadding(14, 4, 14, 4)
            setOnClickListener {
                adjustManualVolume(1)
            }
        }

        // 6. Nút Chia lại màn hình 1 chạm (⊞) khi bị vỡ khung hình sau camera lùi/cuộc gọi
        val btnResplit = Button(this).apply {
            text = "⊞"
            setTextColor(Color.parseColor("#00E5FF"))
            setBackgroundColor(Color.parseColor("#252B36"))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            minimumWidth = 0
            minWidth = 0
            setPadding(14, 2, 14, 2)
            setOnClickListener {
                Toast.makeText(this@FloatingVolumeService, "Đang chia lại màn hình...", Toast.LENGTH_SHORT).show()
                SplitLauncher.launchSavedPair(this@FloatingVolumeService)
            }
        }

        // 7. Nút Giảm sáng ban đêm (🌙 Night Dimmer)
        btnDimmer = Button(this).apply {
            text = "🌙"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#252B36"))
            textSize = 13f
            minimumWidth = 0
            minWidth = 0
            setPadding(12, 2, 12, 2)
            setOnClickListener {
                cycleNightDimmer()
            }
        }

        // 8. Nút APP quay về bảng chọn ứng dụng
        val btnHome = Button(this).apply {
            text = "APP"
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#00E5FF"))
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            minimumWidth = 0
            minWidth = 0
            setPadding(14, 4, 14, 4)
            setOnClickListener {
                val homeIntent = Intent(this@FloatingVolumeService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra("MANUAL_OPEN", true)
                }
                startActivity(homeIntent)
            }
        }

        floatingView.addView(tvDrag)
        floatingView.addView(tvSpeed)
        floatingView.addView(btnDown)
        floatingView.addView(tvVol)
        floatingView.addView(btnUp)
        floatingView.addView(btnResplit)
        floatingView.addView(btnDimmer)
        floatingView.addView(btnHome)
        updateVolDisplay()

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val savedX = prefs.getInt("FLOATING_X", 24)
        val savedY = prefs.getInt("FLOATING_Y", 6)

        barParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
        }

        // Cho phép kéo thả mượt mà bằng tay nắm (⋮⋮) hoặc khu vực tốc độ GPS
        val dragListener = object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = barParams.x
                        initialY = barParams.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        barParams.x = initialX + (event.rawX - initialTouchX).toInt()
                        barParams.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(floatingView, barParams)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        prefs.edit()
                            .putInt("FLOATING_X", barParams.x)
                            .putInt("FLOATING_Y", barParams.y)
                            .apply()
                        return true
                    }
                }
                return false
            }
        }

        tvDrag.setOnTouchListener(dragListener)
        tvSpeed.setOnTouchListener(dragListener)

        windowManager.addView(floatingView, barParams)
        startGpsTracking()
    }

    private fun adjustManualVolume(delta: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val next = (current + delta).coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
        // Cập nhật mức âm lượng nền theo thao tác tay của người lái
        baseVolume = (next - currentSpeedBoost).coerceIn(0, max)
        updateVolDisplay()
    }

    private fun updateVolDisplay() {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val percent = if (max > 0) (current * 100) / max else 0
        tvVol.text = if (percent == 0) "MUTE" else "$percent%"
    }

    private fun cycleNightDimmer() {
        dimLevel = (dimLevel + 1) % 3
        if (dimLevel == 0) {
            removeDimmerOverlay()
            btnDimmer.setBackgroundColor(Color.parseColor("#252B36"))
            Toast.makeText(this, "Độ sáng ban ngày (Tắt lọc tối)", Toast.LENGTH_SHORT).show()
        } else {
            val alphaHex = if (dimLevel == 1) "#66000000" else "#A6000000"
            val label = if (dimLevel == 1) "Giảm sáng ban đêm: Mức 1 (40%)" else "Giảm sáng ban đêm: Mức 2 (65%)"
            showOrUpdateDimmerOverlay(Color.parseColor(alphaHex))
            btnDimmer.setBackgroundColor(Color.parseColor("#D97706"))
            Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showOrUpdateDimmerOverlay(color: Int) {
        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        if (dimmerView == null) {
            dimmerView = View(this).apply {
                setBackgroundColor(color)
            }
            val dimParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                layoutFlag,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            windowManager.addView(dimmerView, dimParams)
            // Đưa thanh điều khiển nổi lên trên lớp phủ tối để luôn rõ nét
            windowManager.removeView(floatingView)
            windowManager.addView(floatingView, barParams)
        } else {
            dimmerView?.setBackgroundColor(color)
        }
    }

    private fun removeDimmerOverlay() {
        dimmerView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
            dimmerView = null
        }
    }

    private fun startGpsTracking() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            tvSpeed.text = "GPS!"
            return
        }
        try {
            locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locationManager?.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                1f,
                this
            )
        } catch (_: Exception) {
            tvSpeed.text = "-- km/h"
        }
    }

    override fun onLocationChanged(location: Location) {
        val speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).roundToInt() else 0
        tvSpeed.text = "$speedKmh km/h"

        val prefs = getSharedPreferences("ZestechSplitPrefs", Context.MODE_PRIVATE)
        val autoVolEnabled = prefs.getBoolean("AUTO_VOL", true)
        if (!autoVolEnabled) {
            currentSpeedBoost = 0
            return
        }

        // Bù âm lượng thông minh chống ồn gầm EcoSport:
        // < 50 km/h: +0 nấc | 50 - 79 km/h: +1 nấc | >= 80 km/h: +2 nấc
        val desiredBoost = when {
            speedKmh >= 80 -> 2
            speedKmh >= 50 -> 1
            else -> 0
        }

        if (desiredBoost != currentSpeedBoost) {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (baseVolume < 0) {
                baseVolume = (current - currentSpeedBoost).coerceIn(0, max)
            }
            currentSpeedBoost = desiredBoost
            val targetVol = (baseVolume + currentSpeedBoost).coerceIn(0, max)
            if (targetVol != current && baseVolume > 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                updateVolDisplay()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    override fun onDestroy() {
        super.onDestroy()
        try {
            locationManager?.removeUpdates(this)
        } catch (_: Exception) {
        }
        removeDimmerOverlay()
        if (::floatingView.isInitialized) {
            try {
                windowManager.removeView(floatingView)
            } catch (_: Exception) {
            }
        }
    }
}
