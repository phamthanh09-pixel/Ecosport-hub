package com.custom.ecosportdrivehub

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.widget.Toast

object SplitLauncher {

    fun launchSavedPair(context: Context) {
        val prefs = context.getSharedPreferences("ZestechSplitPrefs", Context.MODE_PRIVATE)
        val musicKey = prefs.getString("MUSIC_KEY", "YOUTUBE") ?: "YOUTUBE"
        val mapKey = prefs.getString("MAP_KEY", "GMAPS") ?: "GMAPS"
        val autoPlay = prefs.getBoolean("AUTO_PLAY", true)

        val leftPkg = resolveMusicPackage(context, musicKey)
        val rightPkg = resolveMapPackage(mapKey)

        val pm = context.packageManager
        val leftIntent = pm.getLaunchIntentForPackage(leftPkg)
        val rightIntent = pm.getLaunchIntentForPackage(rightPkg)

        if (leftIntent == null) {
            Toast.makeText(context, "Không tìm thấy ứng dụng nhạc đã chọn trên xe!", Toast.LENGTH_SHORT).show()
            return
        }
        if (rightIntent == null) {
            Toast.makeText(context, "Không tìm thấy ứng dụng dẫn đường đã chọn trên xe!", Toast.LENGTH_SHORT).show()
            return
        }

        val handler = Handler(Looper.getMainLooper())

        // Bước 1: Mở Nhạc ở nửa bên trái
        leftIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        context.startActivity(leftIntent)

        // Bước 2: Sau 1.2 giây, mở Dẫn đường ở nửa bên phải
        handler.postDelayed({
            rightIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                rightIntent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
            }
            context.startActivity(rightIntent)
        }, 1200)

        // Bước 3: Tự động gửi lệnh phát nhạc (Auto Media Play) sau 2.4 giây
        if (autoPlay) {
            handler.postDelayed({
                triggerMediaPlay(context)
            }, 2400)
        }
    }

    private fun triggerMediaPlay(context: Context) {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (!audioManager.isMusicActive) {
                val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY)
                val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY)
                audioManager.dispatchMediaKeyEvent(down)
                audioManager.dispatchMediaKeyEvent(up)
            }
        } catch (_: Exception) {
        }
    }

    private fun resolveMusicPackage(context: Context, key: String): String {
        return when (key) {
            "YOUTUBE" -> findInstalledPackage(
                context,
                listOf(
                    "app.revanced.android.youtube",
                    "com.vanced.android.youtube",
                    "com.google.android.youtube"
                )
            ) ?: "com.google.android.youtube"
            "ZING" -> "com.zing.mp3"
            else -> findInstalledPackage(
                context,
                listOf(
                    "com.syu.music",
                    "com.ts.MainUI",
                    "com.microntek.music",
                    "com.tw.music",
                    "com.android.music"
                )
            ) ?: "com.android.music"
        }
    }

    private fun resolveMapPackage(key: String): String {
        return when (key) {
            "NAVITEL" -> "com.navitel"
            "WAZE" -> "com.waze"
            else -> "com.google.android.apps.maps"
        }
    }

    private fun findInstalledPackage(context: Context, candidates: List<String>): String? {
        val installed = context.packageManager.getInstalledApplications(0).map { it.packageName }.toSet()
        return candidates.firstOrNull { it in installed }
    }
}
