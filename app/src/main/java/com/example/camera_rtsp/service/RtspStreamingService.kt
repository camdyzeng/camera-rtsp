package com.example.camera_rtsp.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.camera_rtsp.CameraRtspApplication
import com.example.camera_rtsp.MainActivity
import com.example.camera_rtsp.R
import com.example.camera_rtsp.data.SettingsRepository
import com.example.camera_rtsp.data.StreamingSettingsData
import com.example.camera_rtsp.rtsp.ClientInfo
import com.example.camera_rtsp.rtsp.RtspServerManager
import com.example.camera_rtsp.rtsp.StreamingState
import com.example.camera_rtsp.rtsp.StreamingStats
import kotlinx.coroutines.*
import com.example.camera_rtsp.watchdog.StreamingWatchdog
import kotlinx.coroutines.flow.*

/**
 * Foreground service for RTSP streaming
 * 
 * 架构设计（Context 模式）：
 * - 使用 Context 模式创建 RtspServerManager，推流完全不依赖 UI
 * - 页面切换时推流持续运行，不受影响
 * - 预览功能通过 GlInterface 独立处理
 */
class RtspStreamingService : Service() {
    
    companion object {
        private const val TAG = "RtspStreamingService"
        private const val NOTIFICATION_ID = 1001
        
        const val ACTION_START_STREAMING = "com.example.camera_rtsp.START_STREAMING"
        const val ACTION_STOP_STREAMING = "com.example.camera_rtsp.STOP_STREAMING"
        
        fun startService(context: Context) {
            val intent = Intent(context, RtspStreamingService::class.java).apply {
                action = ACTION_START_STREAMING
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
        
        fun stopService(context: Context) {
            val intent = Intent(context, RtspStreamingService::class.java).apply {
                action = ACTION_STOP_STREAMING
            }
            context.startService(intent)
        }
    }
    
    private val binder = LocalBinder()
    private var rtspServerManager: RtspServerManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var settingsRepository: SettingsRepository? = null
    private var streamingWatchdog: StreamingWatchdog? = null
    
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    private val _isServiceRunning = MutableStateFlow(false)
    val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()
    
    inner class LocalBinder : Binder() {
        fun getService(): RtspStreamingService = this@RtspStreamingService
    }
    
    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service created")
        settingsRepository = SettingsRepository(this)
        // 创建 RtspServerManager（Context 模式）
        rtspServerManager = RtspServerManager(this)
        // 创建看门狗
        streamingWatchdog = StreamingWatchdog(this, this)
    }
    
    override fun onBind(intent: Intent?): IBinder {
        return binder
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_STREAMING -> {
                startForegroundWithNotification()
                _isServiceRunning.value = true
            }
            ACTION_STOP_STREAMING -> {
                stopStreaming()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                _isServiceRunning.value = false
            }
        }
        return START_STICKY
    }
    
    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "Service destroyed")
        streamingWatchdog?.stop()
        serviceScope.cancel()
        releaseWakeLock()
        rtspServerManager?.release()
        _isServiceRunning.value = false
    }
    
    /**
     * Initialize streaming (Context 模式，不需要 OpenGlView)
     */
    fun initializeStreaming(settings: StreamingSettingsData) {
        rtspServerManager?.initialize(settings)
    }
    
    /**
     * Start streaming
     */
    fun startStreaming(): Boolean {
        acquireWakeLock()
        val success = rtspServerManager?.startStreaming() ?: false
        if (success) {
            // 启动看门狗
            streamingWatchdog?.start()
        }
        return success
    }
    
    /**
     * Stop streaming
     */
    fun stopStreaming() {
        // 停止看门狗
        streamingWatchdog?.stop()
        rtspServerManager?.stopStreaming()
        releaseWakeLock()
    }
    
    /**
     * Update settings
     */
    fun updateSettings(settings: StreamingSettingsData) {
        rtspServerManager?.updateSettings(settings)
    }
    
    /**
     * Switch camera
     */
    fun switchCamera() {
        rtspServerManager?.switchCamera()
    }
    
    /**
     * Toggle flash
     */
    fun toggleFlash(): Boolean {
        return rtspServerManager?.toggleFlash() ?: false
    }
    
    /**
     * Set zoom level
     */
    fun setZoom(level: Float) {
        rtspServerManager?.setZoom(level)
    }
    
    /**
     * Get streaming state flow
     */
    fun getStreamingState(): StateFlow<StreamingState> {
        return rtspServerManager?.streamingState ?: MutableStateFlow(StreamingState.Idle)
    }
    
    /**
     * Get connected clients flow
     */
    fun getConnectedClients(): StateFlow<List<ClientInfo>> {
        return rtspServerManager?.connectedClients ?: MutableStateFlow(emptyList())
    }
    
    /**
     * Get streaming stats flow
     */
    fun getStreamingStats(): StateFlow<StreamingStats> {
        return rtspServerManager?.streamingStats ?: MutableStateFlow(StreamingStats())
    }
    
    /**
     * Get server URL flow (向后兼容，返回第一个地址)
     */
    fun getServerUrl(): StateFlow<String?> {
        return rtspServerManager?.serverUrl ?: MutableStateFlow(null)
    }
    
    /**
     * Get all server URLs flow (支持 IPv4/IPv6 双栈)
     */
    fun getServerUrls(): StateFlow<List<String>> {
        return rtspServerManager?.serverUrls ?: MutableStateFlow(emptyList())
    }
    
    /**
     * Get all server addresses with type info
     */
    fun getServerAddresses(): StateFlow<List<com.example.camera_rtsp.rtsp.AddressInfo>> {
        return rtspServerManager?.serverAddresses ?: MutableStateFlow(emptyList())
    }
    
    /**
     * Check if streaming
     */
    fun isStreaming(): Boolean = rtspServerManager?.isStreaming() ?: false
    
    /**
     * Configure watchdog
     */
    fun configureWatchdog(
        autoRecovery: Boolean = true,
        memoryMonitor: Boolean = true,
        networkMonitor: Boolean = true
    ) {
        streamingWatchdog?.configure(autoRecovery, memoryMonitor, networkMonitor)
    }
    
    /**
     * Get watchdog status
     */
    fun getWatchdogStatus() = streamingWatchdog?.getStatus()
    
    private fun startForegroundWithNotification() {
        val notification = createNotification("RTSP Server Ready", "Tap to open app")
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID, 
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }
    
    fun updateNotification(title: String, content: String) {
        val notification = createNotification(title, content)
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)
    }
    
    private fun createNotification(title: String, content: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RtspStreamingService::class.java).apply {
                action = ACTION_STOP_STREAMING
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        return NotificationCompat.Builder(this, CameraRtspApplication.CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
    
    @Suppress("DEPRECATION")
    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "CameraRtsp::StreamingWakeLock"
            )
        }
        wakeLock?.acquire(10 * 60 * 60 * 1000L) // 10 hours max
    }
    
    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
        }
        wakeLock = null
    }
}
