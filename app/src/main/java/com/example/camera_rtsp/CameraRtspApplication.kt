package com.example.camera_rtsp

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class CameraRtspApplication : Application() {
    
    companion object {
        const val CHANNEL_ID = "rtsp_streaming_channel"
        const val CHANNEL_NAME = "RTSP Streaming"
    }
    
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "RTSP streaming service notification"
                setShowBadge(false)
            }
            
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
}
