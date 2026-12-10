package com.panda61.calibrado

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*

class MidiKeepAliveService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val chId = "panda_midi_ch"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(chId, "Panda MIDI Puente", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
        val n = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, chId).setContentTitle("Panda 61 Calibrado Activo")
                .setContentText("Puente MIDI hacia Audio Evolution Mobile")
                .setSmallIcon(android.R.drawable.ic_media_play).build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setContentTitle("Panda 61 Calibrado Activo")
                .setSmallIcon(android.R.drawable.ic_media_play).build()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(101, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(101, n)
        }
        return START_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
