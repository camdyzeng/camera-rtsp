package com.example.camera_rtsp.watchdog

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.camera_rtsp.rtsp.StreamingState
import com.example.camera_rtsp.service.RtspStreamingService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 推流看门狗 - 监控推流健康状态并自动恢复
 * 
 * 功能：
 * 1. 健康检查：监控推流状态和心跳
 * 2. 异常恢复：自动重启失败的推流
 * 3. 资源监控：检测内存和网络状态
 * 4. 智能重试：指数退避重试机制
 */
class StreamingWatchdog(
    private val context: Context,
    private val service: RtspStreamingService
) {
    companion object {
        private const val TAG = "StreamingWatchdog"
        
        // 检查间隔
        private const val HEALTH_CHECK_INTERVAL = 30_000L // 30秒
        private const val HEARTBEAT_TIMEOUT = 60_000L     // 60秒心跳超时
        
        // 重试配置
        private const val MAX_RETRY_COUNT = 5
        private const val INITIAL_RETRY_DELAY = 5_000L    // 5秒
        private const val MAX_RETRY_DELAY = 300_000L      // 5分钟
        
        // 内存阈值 (MB)
        private const val MEMORY_WARNING_THRESHOLD = 100
        private const val MEMORY_CRITICAL_THRESHOLD = 200
    }
    
    private val watchdogScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    
    // 状态跟踪
    private val isRunning = AtomicBoolean(false)
    private val lastHeartbeat = AtomicLong(System.currentTimeMillis())
    private val retryCount = AtomicLong(0)
    private val lastStreamingState = AtomicLong(0)
    
    // 配置
    private var autoRecoveryEnabled = true
    private var memoryMonitorEnabled = true
    private var networkMonitorEnabled = true
    
    /**
     * 启动看门狗
     */
    fun start() {
        if (isRunning.compareAndSet(false, true)) {
            Log.i(TAG, "Starting streaming watchdog")
            startHealthCheck()
            startHeartbeatMonitor()
            if (memoryMonitorEnabled) startMemoryMonitor()
            if (networkMonitorEnabled) startNetworkMonitor()
        }
    }
    
    /**
     * 停止看门狗
     */
    fun stop() {
        if (isRunning.compareAndSet(true, false)) {
            Log.i(TAG, "Stopping streaming watchdog")
            watchdogScope.cancel()
        }
    }
    
    /**
     * 更新心跳
     */
    fun updateHeartbeat() {
        lastHeartbeat.set(System.currentTimeMillis())
    }
    
    /**
     * 健康检查
     */
    private fun startHealthCheck() {
        watchdogScope.launch {
            while (isRunning.get()) {
                try {
                    performHealthCheck()
                } catch (e: Exception) {
                    Log.e(TAG, "Health check error", e)
                }
                delay(HEALTH_CHECK_INTERVAL)
            }
        }
    }
    
    /**
     * 执行健康检查
     */
    private suspend fun performHealthCheck() {
        val streamingState = service.getStreamingState().value
        val currentTime = System.currentTimeMillis()
        
        Log.d(TAG, "Health check - State: $streamingState, Heartbeat: ${currentTime - lastHeartbeat.get()}ms ago")
        
        when (streamingState) {
            is StreamingState.Error -> {
                Log.w(TAG, "Detected error state: ${streamingState.message}")
                    if (autoRecoveryEnabled) {
                        watchdogScope.launch {
                            attemptRecovery("Error state detected")
                        }
                    }
            }
            
            is StreamingState.Streaming -> {
                // 检查心跳超时
                    if (currentTime - lastHeartbeat.get() > HEARTBEAT_TIMEOUT) {
                        Log.w(TAG, "Heartbeat timeout detected")
                        if (autoRecoveryEnabled) {
                            watchdogScope.launch {
                                attemptRecovery("Heartbeat timeout")
                            }
                        }
                    }
                // 重置重试计数
                retryCount.set(0)
            }
            
            is StreamingState.Preparing -> {
                // 检查是否卡在准备状态太久
                val stateTime = currentTime - lastStreamingState.get()
                    if (stateTime > 60_000) { // 1分钟
                        Log.w(TAG, "Stuck in preparing state for ${stateTime}ms")
                        if (autoRecoveryEnabled) {
                            watchdogScope.launch {
                                attemptRecovery("Stuck in preparing state")
                            }
                        }
                    }
            }
            
            else -> {
                lastStreamingState.set(currentTime)
            }
        }
    }
    
    /**
     * 心跳监控
     */
    private fun startHeartbeatMonitor() {
        watchdogScope.launch {
            service.getStreamingStats().collect { stats ->
                if (stats.bitrate > 0) {
                    updateHeartbeat()
                }
            }
        }
    }
    
    /**
     * 内存监控
     */
    private fun startMemoryMonitor() {
        watchdogScope.launch {
            while (isRunning.get()) {
                try {
                    checkMemoryUsage()
                } catch (e: Exception) {
                    Log.e(TAG, "Memory monitor error", e)
                }
                delay(60_000) // 每分钟检查一次
            }
        }
    }
    
    /**
     * 检查内存使用情况
     */
    private fun checkMemoryUsage() {
        val runtime = Runtime.getRuntime()
        val usedMemory = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024 // MB
        val maxMemory = runtime.maxMemory() / 1024 / 1024 // MB
        val memoryPercent = (usedMemory * 100 / maxMemory).toInt()
        
        Log.d(TAG, "Memory usage: ${usedMemory}MB / ${maxMemory}MB (${memoryPercent}%)")
        
        when {
            usedMemory > MEMORY_CRITICAL_THRESHOLD -> {
                Log.e(TAG, "Critical memory usage: ${usedMemory}MB")
                if (autoRecoveryEnabled) {
                    // 强制垃圾回收
                    System.gc()
                    // 考虑降级配置或重启推流
                    watchdogScope.launch {
                        attemptRecovery("Critical memory usage")
                    }
                }
            }
            
            usedMemory > MEMORY_WARNING_THRESHOLD -> {
                Log.w(TAG, "High memory usage: ${usedMemory}MB")
                // 建议垃圾回收
                System.gc()
            }
        }
    }
    
    /**
     * 网络监控
     */
    private fun startNetworkMonitor() {
        watchdogScope.launch {
            service.getConnectedClients().collect { clients ->
                Log.d(TAG, "Connected clients: ${clients.size}")
                // 如果有客户端但推流状态异常，可能需要恢复
                if (clients.isNotEmpty() && service.getStreamingState().value !is StreamingState.Streaming) {
                    Log.w(TAG, "Clients connected but not streaming")
                    if (autoRecoveryEnabled) {
                        watchdogScope.launch {
                            attemptRecovery("Clients connected but not streaming")
                        }
                    }
                }
            }
        }
    }
    
    /**
     * 尝试恢复推流
     */
    private suspend fun attemptRecovery(reason: String) {
        val currentRetry = retryCount.incrementAndGet()
        
        if (currentRetry > MAX_RETRY_COUNT) {
            Log.e(TAG, "Max retry count reached, giving up recovery")
            return
        }
        
        // 计算退避延迟
        val delay = minOf(
            INITIAL_RETRY_DELAY * (1L shl (currentRetry - 1).toInt()),
            MAX_RETRY_DELAY
        )
        
        Log.i(TAG, "Attempting recovery #$currentRetry for: $reason (delay: ${delay}ms)")
        
        try {
            // 停止当前推流
            mainHandler.post {
                service.stopStreaming()
            }
            
            // 等待延迟
            delay(delay)
            
            // 重新开始推流
            mainHandler.post {
                val success = service.startStreaming()
                if (success) {
                    Log.i(TAG, "Recovery successful")
                    retryCount.set(0) // 重置重试计数
                } else {
                    Log.w(TAG, "Recovery failed")
                }
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Recovery attempt failed", e)
        }
    }
    
    /**
     * 配置看门狗
     */
    fun configure(
        autoRecovery: Boolean = true,
        memoryMonitor: Boolean = true,
        networkMonitor: Boolean = true
    ) {
        autoRecoveryEnabled = autoRecovery
        memoryMonitorEnabled = memoryMonitor
        networkMonitorEnabled = networkMonitor
        
        Log.i(TAG, "Watchdog configured - AutoRecovery: $autoRecovery, MemoryMonitor: $memoryMonitor, NetworkMonitor: $networkMonitor")
    }
    
    /**
     * 获取看门狗状态
     */
    fun getStatus(): WatchdogStatus {
        return WatchdogStatus(
            isRunning = isRunning.get(),
            retryCount = retryCount.get(),
            lastHeartbeat = lastHeartbeat.get(),
            autoRecoveryEnabled = autoRecoveryEnabled
        )
    }
}

/**
 * 看门狗状态
 */
data class WatchdogStatus(
    val isRunning: Boolean,
    val retryCount: Long,
    val lastHeartbeat: Long,
    val autoRecoveryEnabled: Boolean
)