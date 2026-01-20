package com.example.camera_rtsp.rtsp

import android.content.Context
import android.util.Log
import com.example.camera_rtsp.data.*
import com.pedro.common.ConnectChecker
import com.pedro.common.VideoCodec
import com.pedro.common.AudioCodec
import com.pedro.encoder.input.video.CameraHelper
import com.pedro.rtspserver.RtspServerCamera2
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Streaming state
 */
sealed class StreamingState {
    object Idle : StreamingState()
    object Preparing : StreamingState()
    object Streaming : StreamingState()
    data class Error(val message: String) : StreamingState()
}

/**
 * Client connection info
 */
data class ClientInfo(
    val id: Int,
    val address: String,
    val connectedAt: Long = System.currentTimeMillis()
)

/**
 * Streaming statistics
 */
data class StreamingStats(
    val bitrate: Long = 0,
    val fps: Double = 0.0,
    val droppedFrames: Int = 0,
    val sentBytes: Long = 0,
    val uptime: Long = 0
)

/**
 * 网络地址类型
 */
enum class AddressType(val displayName: String, val sortOrder: Int) {
    IPV4("IPv4", 0),
    MOBILE("移动数据", 1),
    WIFI("WiFi", 2),
    OTHER_IPV6("IPv6", 3)
}

/**
 * 带类型信息的地址
 */
data class AddressInfo(
    val url: String,
    val type: AddressType,
    val interfaceName: String = ""
)

/**
 * RTSP Server Manager - handles all streaming operations
 * 
 * 架构设计（Context 模式）：
 * - 使用 Context 模式创建 RtspServerCamera2，推流完全不依赖于 Surface
 * - 推流在后台持续运行，不受页面切换影响
 * - 预览功能由 RtspServerCamera2 内部的 GlInterface 处理
 * - 页面切换时：预览停止，推流继续
 */
class RtspServerManager(
    private val context: Context
) : ConnectChecker {
    
    companion object {
        private const val TAG = "RtspServerManager"
        
        /**
         * 获取安全的帧率（不超过分辨率支持的最大帧率）
         * 高分辨率 + 高帧率会导致摄像头初始化失败或黑屏
         */
        fun getSafeFrameRate(resolution: VideoResolution, requestedFps: Int): Int {
            val safeFps = requestedFps.coerceAtMost(resolution.maxFps)
            if (safeFps != requestedFps) {
                Log.w(TAG, "Requested fps $requestedFps exceeds max ${resolution.maxFps} for ${resolution.displayName}, using $safeFps")
            }
            return safeFps
        }
    }
    
    private var rtspServerCamera: RtspServerCamera2? = null
    
    private val _streamingState = MutableStateFlow<StreamingState>(StreamingState.Idle)
    val streamingState: StateFlow<StreamingState> = _streamingState.asStateFlow()
    
    private val _connectedClients = MutableStateFlow<List<ClientInfo>>(emptyList())
    val connectedClients: StateFlow<List<ClientInfo>> = _connectedClients.asStateFlow()
    
    private val _streamingStats = MutableStateFlow(StreamingStats())
    val streamingStats: StateFlow<StreamingStats> = _streamingStats.asStateFlow()
    
    private val _serverUrl = MutableStateFlow<String?>(null)
    val serverUrl: StateFlow<String?> = _serverUrl.asStateFlow()
    
    // 支持 IPv4/IPv6 双栈，返回所有可用的服务器地址
    private val _serverUrls = MutableStateFlow<List<String>>(emptyList())
    val serverUrls: StateFlow<List<String>> = _serverUrls.asStateFlow()
    
    // 带类型信息的地址列表
    private val _serverAddresses = MutableStateFlow<List<AddressInfo>>(emptyList())
    val serverAddresses: StateFlow<List<AddressInfo>> = _serverAddresses.asStateFlow()
    
    // 预览状态
    private val _isPreviewActive = MutableStateFlow(false)
    val isPreviewActive: StateFlow<Boolean> = _isPreviewActive.asStateFlow()
    
    private var startTime: Long = 0
    private var currentSettings: StreamingSettingsData = StreamingSettingsData()
    private var clientIdCounter = 0
    
    // 统计信息更新协程
    private var statsJob: Job? = null
    private val coroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    /**
     * Initialize the RTSP server with Context only (Context 模式)
     * 推流不依赖任何 UI 组件，可以在后台持续运行
     */
    fun initialize(settings: StreamingSettingsData): Boolean {
        this.currentSettings = settings
        
        return try {
            // Release previous instance if exists
            rtspServerCamera?.let {
                if (it.isStreaming) {
                    it.stopStream()
                }
                if (it.isOnPreview) {
                    it.stopPreview()
                }
            }
            
            Log.d(TAG, "Creating RtspServerCamera2 (Context mode) with port ${currentSettings.serverPort}")
            // 使用 Context 模式：RtspServerCamera2(context, connectChecker, port)
            rtspServerCamera = RtspServerCamera2(context, this, currentSettings.serverPort)
            Log.d(TAG, "RtspServerCamera2 created successfully (Context mode)")
            _streamingState.value = StreamingState.Idle
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create RtspServerCamera2", e)
            _streamingState.value = StreamingState.Error("Server creation failed: ${e.message}")
            false
        }
    }
    
    /**
     * Update settings
     */
    fun updateSettings(settings: StreamingSettingsData) {
        this.currentSettings = settings
    }
    
    /**
     * Prepare and start streaming (without preview)
     * 在 Context 模式下，推流不需要预览
     */
    fun startStreaming(): Boolean {
        val camera = rtspServerCamera
        if (camera == null) {
            Log.e(TAG, "rtspServerCamera is null, call initialize first")
            _streamingState.value = StreamingState.Error("Server not initialized")
            return false
        }
        
        _streamingState.value = StreamingState.Preparing
        Log.d(TAG, "Starting streaming with settings: ${currentSettings}")
        
        try {
            // 获取安全的帧率（避免高分辨率+高帧率导致黑屏/ANR）
            val safeFrameRate = getSafeFrameRate(currentSettings.resolution, currentSettings.frameRate)
            
            // Set video codec
            val videoCodec = when (currentSettings.videoCodec) {
                com.example.camera_rtsp.data.VideoCodec.H264 -> VideoCodec.H264
                com.example.camera_rtsp.data.VideoCodec.H265 -> VideoCodec.H265
            }
            camera.setVideoCodec(videoCodec)
            Log.d(TAG, "Video codec set to: $videoCodec")
            
            // Set audio codec if enabled
            if (currentSettings.audioEnabled) {
                val audioCodec = when (currentSettings.audioCodec) {
                    com.example.camera_rtsp.data.AudioCodec.AAC -> AudioCodec.AAC
                    com.example.camera_rtsp.data.AudioCodec.G711 -> AudioCodec.G711
                    com.example.camera_rtsp.data.AudioCodec.OPUS -> AudioCodec.OPUS
                }
                camera.setAudioCodec(audioCodec)
                Log.d(TAG, "Audio codec set to: $audioCodec")
            }
            
            // Prepare video: width, height, fps, bitrate, iFrameInterval, rotation
            Log.d(TAG, "Preparing video: ${currentSettings.resolution.width}x${currentSettings.resolution.height}, " +
                    "fps=$safeFrameRate (requested: ${currentSettings.frameRate}), bitrate=${currentSettings.videoBitrate}kbps, " +
                    "rotation=${currentSettings.cameraRotation.degrees}°")
            val videoPrepared = camera.prepareVideo(
                currentSettings.resolution.width,
                currentSettings.resolution.height,
                safeFrameRate,                            // 使用安全帧率
                currentSettings.videoBitrate * 1000,     // bitrate (bps)
                currentSettings.iFrameInterval,
                currentSettings.cameraRotation.degrees   // 使用手动设置的旋转角度
            )
            
            if (!videoPrepared) {
                Log.e(TAG, "Failed to prepare video")
                _streamingState.value = StreamingState.Error("Failed to prepare video")
                return false
            }
            Log.d(TAG, "Video prepared successfully")
            
            // Prepare audio if enabled
            // 参数顺序：bitrate, sampleRate, isStereo, echoCanceler, noiseSuppressor (5参数版本)
            if (currentSettings.audioEnabled) {
                Log.d(TAG, "Preparing audio: bitrate=${currentSettings.audioBitrate}kbps, " +
                        "sampleRate=${currentSettings.audioSampleRate}, stereo=${currentSettings.audioStereo}, " +
                        "echoCanceler=${currentSettings.echoCanceler}, noiseSuppressor=${currentSettings.noiseSuppressor}")
                val audioPrepared = camera.prepareAudio(
                    currentSettings.audioBitrate * 1000,   // bitrate (bps)
                    currentSettings.audioSampleRate,       // sampleRate (Hz)
                    currentSettings.audioStereo,           // isStereo
                    currentSettings.echoCanceler,          // echoCanceler
                    currentSettings.noiseSuppressor        // noiseSuppressor
                )
                
                if (!audioPrepared) {
                    Log.w(TAG, "Failed to prepare audio, continuing without audio")
                } else {
                    Log.d(TAG, "Audio prepared successfully")
                }
            }
            
            // Context 模式下，startPreview 会启动摄像头但不显示预览
            // 这是推流所必需的，因为需要从摄像头获取数据
            // 使用 5 参数版本：facing, width, height, fps, rotation
            Log.d(TAG, "Starting camera capture (no preview) with camera: ${currentSettings.cameraFacing}, " +
                    "fps=$safeFrameRate, rotation=${currentSettings.cameraRotation.degrees}°")
            camera.startPreview(
                if (currentSettings.cameraFacing == CameraFacing.FRONT) 
                    CameraHelper.Facing.FRONT 
                else 
                    CameraHelper.Facing.BACK,
                currentSettings.resolution.width,
                currentSettings.resolution.height,
                safeFrameRate,                            // 使用安全帧率
                currentSettings.cameraRotation.degrees   // 使用手动设置的旋转角度
            )
            Log.d(TAG, "Camera capture started")
            
            // 设置前置摄像头镜像翻转
            // 前置摄像头默认是镜像的，需要翻转输出流让观众看到正常画面
            val isFrontCamera = currentSettings.cameraFacing == CameraFacing.FRONT
            try {
                camera.getGlInterface().setIsStreamHorizontalFlip(isFrontCamera)
                Log.d(TAG, "Stream horizontal flip set to: $isFrontCamera (front camera: $isFrontCamera)")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to set stream horizontal flip: ${e.message}")
            }
            
            // Start RTSP server
            Log.d(TAG, "Starting RTSP server on port ${currentSettings.serverPort}")
            camera.startStream()
            Log.d(TAG, "RTSP server started, isStreaming=${camera.isStreaming}")
            
            startTime = System.currentTimeMillis()
            _streamingState.value = StreamingState.Streaming
            
            // Generate server URLs (支持 IPv4/IPv6 双栈)
            val path = if (currentSettings.serverPath.startsWith("/")) currentSettings.serverPath else "/${currentSettings.serverPath}"
            val allAddresses = getAllLocalAddressesWithType()
            val addressInfos = allAddresses.map { (addr, type, iface) -> 
                AddressInfo(
                    url = "rtsp://$addr:${currentSettings.serverPort}$path",
                    type = type,
                    interfaceName = iface
                )
            }.sortedBy { it.type.sortOrder }
            _serverAddresses.value = addressInfos
            
            // 保持向后兼容
            val urls = addressInfos.map { it.url }
            _serverUrls.value = urls
            _serverUrl.value = urls.firstOrNull()
            
            // 启动统计信息定时更新
            startStatsUpdate()
            
            Log.d(TAG, "Streaming started at ${_serverUrl.value}")
            return true
            
        } catch (e: Exception) {
            Log.e(TAG, "Error starting stream", e)
            _streamingState.value = StreamingState.Error(e.message ?: "Unknown error")
            return false
        }
    }
    
    /**
     * 启动统计信息定时更新
     */
    private fun startStatsUpdate() {
        statsJob?.cancel()
        statsJob = coroutineScope.launch {
            while (isActive) {
                updateStats()
                delay(1000) // 每秒更新一次
            }
        }
    }
    
    /**
     * 停止统计信息更新
     */
    private fun stopStatsUpdate() {
        statsJob?.cancel()
        statsJob = null
    }
    
    /**
     * 更新统计信息
     */
    private fun updateStats() {
        val camera = rtspServerCamera ?: return
        if (!camera.isStreaming) return
        
        try {
            // 获取客户端数量
            val numClients = camera.getStreamClient().getNumClients()
            
            // 更新客户端列表（简化处理，只更新数量）
            val currentCount = _connectedClients.value.size
            if (numClients != currentCount) {
                if (numClients > currentCount) {
                    // 添加新客户端
                    val newClients = _connectedClients.value.toMutableList()
                    repeat(numClients - currentCount) {
                        newClients.add(ClientInfo(clientIdCounter++, "Client"))
                    }
                    _connectedClients.value = newClients
                } else {
                    // 移除客户端
                    _connectedClients.value = _connectedClients.value.take(numClients)
                }
            }
            
            // 更新统计信息
            _streamingStats.value = _streamingStats.value.copy(
                uptime = if (startTime > 0) System.currentTimeMillis() - startTime else 0
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error updating stats", e)
        }
    }
    
    /**
     * Stop streaming
     */
    fun stopStreaming() {
        stopStatsUpdate()
        
        rtspServerCamera?.let { camera ->
            if (camera.isStreaming) {
                camera.stopStream()
            }
            if (camera.isOnPreview) {
                camera.stopPreview()
            }
        }
        
        _streamingState.value = StreamingState.Idle
        _connectedClients.value = emptyList()
        _serverUrl.value = null
        _streamingStats.value = StreamingStats()
        _isPreviewActive.value = false
        startTime = 0
    }
    
    /**
     * Switch camera
     */
    fun switchCamera() {
        rtspServerCamera?.let { camera ->
            camera.switchCamera()
            
            // 切换后更新翻转状态
            // 获取当前摄像头朝向并设置相应的翻转
            val isFrontNow = camera.getCameraFacing() == CameraHelper.Facing.FRONT
            try {
                camera.getGlInterface().setIsStreamHorizontalFlip(isFrontNow)
                Log.d(TAG, "Camera switched, stream horizontal flip updated to: $isFrontNow (front camera: $isFrontNow)")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to update stream horizontal flip after camera switch: ${e.message}")
            }
        }
    }
    
    /**
     * Toggle flashlight
     */
    fun toggleFlash(): Boolean {
        rtspServerCamera?.let { camera ->
            if (camera.isLanternSupported) {
                if (camera.isLanternEnabled) {
                    camera.disableLantern()
                } else {
                    try {
                        camera.enableLantern()
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to enable lantern", e)
                        return false
                    }
                }
                return camera.isLanternEnabled
            }
        }
        return false
    }
    
    /**
     * Set zoom level (0.0 to 1.0)
     */
    fun setZoom(level: Float) {
        rtspServerCamera?.setZoom(level)
    }
    
    /**
     * Get zoom range
     */
    fun getZoomRange(): ClosedFloatingPointRange<Float> {
        return 0f..1f
    }
    
    /**
     * Check if streaming
     */
    fun isStreaming(): Boolean = rtspServerCamera?.isStreaming == true
    
    /**
     * Check if previewing
     */
    fun isOnPreview(): Boolean = rtspServerCamera?.isOnPreview == true
    
    /**
     * Release resources
     */
    fun release() {
        stopStreaming()
        coroutineScope.cancel()
        rtspServerCamera = null
    }
    
    // ConnectChecker implementation
    override fun onConnectionStarted(url: String) {
        Log.d(TAG, "Connection started: $url")
    }
    
    override fun onConnectionSuccess() {
        Log.d(TAG, "Connection success")
        _streamingState.value = StreamingState.Streaming
        
        // Add client
        val clientInfo = ClientInfo(
            id = clientIdCounter++,
            address = "Client"
        )
        _connectedClients.value = _connectedClients.value + clientInfo
    }
    
    override fun onConnectionFailed(reason: String) {
        Log.e(TAG, "Connection failed: $reason")
        _streamingState.value = StreamingState.Error(reason)
    }
    
    override fun onNewBitrate(bitrate: Long) {
        _streamingStats.value = _streamingStats.value.copy(
            bitrate = bitrate,
            uptime = if (startTime > 0) System.currentTimeMillis() - startTime else 0
        )
    }
    
    override fun onDisconnect() {
        Log.d(TAG, "Disconnected")
        // Remove last client
        if (_connectedClients.value.isNotEmpty()) {
            _connectedClients.value = _connectedClients.value.dropLast(1)
        }
    }
    
    override fun onAuthError() {
        Log.e(TAG, "Auth error")
        _streamingState.value = StreamingState.Error("Authentication error")
    }
    
    override fun onAuthSuccess() {
        Log.d(TAG, "Auth success")
    }
    
    /**
     * Get all local IP addresses with type information
     * 支持双栈：同时返回 IPv4 和 IPv6 地址，并标注类型
     * 自动过滤 IMS/VoLTE 专用通道（只有 IPv6 没有 IPv4 的移动数据接口）
     * @return Triple(地址, 类型, 接口名)
     */
    private fun getAllLocalAddressesWithType(): List<Triple<String, AddressType, String>> {
        val addresses = mutableListOf<Triple<String, AddressType, String>>()
        // 记录每个接口是否有 IPv4 地址（用于判断 IMS/VoLTE）
        val interfaceHasIpv4 = mutableSetOf<String>()
        
        try {
            // 第一遍：收集所有地址，并记录哪些接口有 IPv4
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
            val interfaceList = interfaces.toList()
            
            // 先找出所有有 IPv4 地址的接口
            for (networkInterface in interfaceList) {
                if (!networkInterface.isUp || networkInterface.isLoopback) continue
                val ifaceName = networkInterface.name
                
                for (address in networkInterface.inetAddresses) {
                    if (address is java.net.Inet4Address && !address.isLoopbackAddress) {
                        interfaceHasIpv4.add(ifaceName)
                        break
                    }
                }
            }
            
            Log.d(TAG, "Interfaces with IPv4: $interfaceHasIpv4")
            
            // 第二遍：收集地址，过滤 IMS/VoLTE 专用通道
            for (networkInterface in interfaceList) {
                val ifaceName = networkInterface.name
                // 跳过未启用或回环接口
                if (!networkInterface.isUp || networkInterface.isLoopback) continue
                
                // 判断是否是移动数据接口
                val isMobileInterface = ifaceName.startsWith("ccmni") || 
                                        ifaceName.startsWith("rmnet") ||
                                        ifaceName.startsWith("pdp")
                
                // 如果是移动数据接口且没有 IPv4，则是 IMS/VoLTE 专用通道，跳过
                val isImsVolte = isMobileInterface && !interfaceHasIpv4.contains(ifaceName)
                if (isImsVolte) {
                    Log.d(TAG, "Skipping IMS/VoLTE interface: $ifaceName (no IPv4)")
                    continue
                }
                
                for (address in networkInterface.inetAddresses) {
                    if (address.isLoopbackAddress) continue
                    
                    when (address) {
                        is java.net.Inet4Address -> {
                            val hostAddress = address.hostAddress
                            if (hostAddress != null) {
                                addresses.add(Triple(hostAddress, AddressType.IPV4, ifaceName))
                            }
                        }
                        is java.net.Inet6Address -> {
                            val hostAddress = address.hostAddress
                            if (hostAddress != null) {
                                // 移除作用域 ID（如 %wlan0）
                                val cleanAddress = hostAddress.split("%")[0]
                                // 排除链路本地地址 (fe80::) 和唯一本地地址 (fc00::, fd00::)
                                if (!cleanAddress.startsWith("fe80", ignoreCase = true) &&
                                    !cleanAddress.startsWith("fc00", ignoreCase = true) &&
                                    !cleanAddress.startsWith("fd00", ignoreCase = true)) {
                                    // IPv6 地址在 URL 中需要用方括号包围
                                    val formattedAddress = "[$cleanAddress]"
                                    
                                    // 判断地址类型
                                    val type = when {
                                        // 移动数据接口 (ccmni0, rmnet0 等)
                                        isMobileInterface -> AddressType.MOBILE
                                        
                                        // WiFi 接口
                                        ifaceName.startsWith("wlan") -> AddressType.WIFI
                                        
                                        else -> AddressType.OTHER_IPV6
                                    }
                                    
                                    addresses.add(Triple(formattedAddress, type, ifaceName))
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting IP addresses", e)
        }
        
        Log.d(TAG, "Available addresses with types: $addresses")
        
        return if (addresses.isEmpty()) {
            listOf(Triple("0.0.0.0", AddressType.IPV4, "unknown"))
        } else {
            addresses
        }
    }
    
    /**
     * Get all local IP addresses (IPv4 and IPv6)
     * 支持双栈：同时返回 IPv4 和 IPv6 地址
     * @return 地址列表，IPv4 在前，IPv6 在后
     * @deprecated 使用 getAllLocalAddressesWithType() 获取带类型的地址
     */
    private fun getAllLocalIpAddresses(): List<String> {
        return getAllLocalAddressesWithType().map { it.first }
    }
    
    /**
     * Get local IP address (保持向后兼容)
     * @deprecated 使用 getAllLocalIpAddresses() 获取所有地址
     */
    private fun getLocalIpAddress(): String {
        return getAllLocalIpAddresses().firstOrNull() ?: "0.0.0.0"
    }
}
