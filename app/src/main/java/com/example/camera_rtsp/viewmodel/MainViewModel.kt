package com.example.camera_rtsp.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.camera_rtsp.data.SettingsRepository
import com.example.camera_rtsp.data.StreamingSettingsData
import com.example.camera_rtsp.rtsp.AddressInfo
import com.example.camera_rtsp.rtsp.ClientInfo
import com.example.camera_rtsp.rtsp.StreamingState
import com.example.camera_rtsp.rtsp.StreamingStats
import com.example.camera_rtsp.service.RtspStreamingService
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/**
 * MainViewModel - 主视图模型
 * 
 * 架构设计（Context 模式）：
 * - 推流状态由 Service 管理，ViewModel 只负责收集和转发状态
 * - 不再需要 needsPreviewRestart 状态，因为推流不依赖 Surface
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {
    
    private val settingsRepository = SettingsRepository(application)
    
    // Settings
    val settings: StateFlow<StreamingSettingsData> = settingsRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = StreamingSettingsData()
        )
    
    // Service binding
    private var streamingService: RtspStreamingService? = null
    
    private val _isServiceBound = MutableStateFlow(false)
    val isServiceBound: StateFlow<Boolean> = _isServiceBound.asStateFlow()
    
    // Streaming state from service
    private val _streamingState = MutableStateFlow<StreamingState>(StreamingState.Idle)
    val streamingState: StateFlow<StreamingState> = _streamingState.asStateFlow()
    
    private val _connectedClients = MutableStateFlow<List<ClientInfo>>(emptyList())
    val connectedClients: StateFlow<List<ClientInfo>> = _connectedClients.asStateFlow()
    
    private val _streamingStats = MutableStateFlow(StreamingStats())
    val streamingStats: StateFlow<StreamingStats> = _streamingStats.asStateFlow()
    
    private val _serverUrl = MutableStateFlow<String?>(null)
    val serverUrl: StateFlow<String?> = _serverUrl.asStateFlow()
    
    // 支持 IPv4/IPv6 双栈，所有可用的服务器地址
    private val _serverUrls = MutableStateFlow<List<String>>(emptyList())
    val serverUrls: StateFlow<List<String>> = _serverUrls.asStateFlow()
    
    // 带类型信息的地址列表
    private val _serverAddresses = MutableStateFlow<List<AddressInfo>>(emptyList())
    val serverAddresses: StateFlow<List<AddressInfo>> = _serverAddresses.asStateFlow()
    
    // UI state
    private val _zoomLevel = MutableStateFlow(0f)
    val zoomLevel: StateFlow<Float> = _zoomLevel.asStateFlow()
    
    private val _flashEnabled = MutableStateFlow(false)
    val flashEnabled: StateFlow<Boolean> = _flashEnabled.asStateFlow()
    
    /**
     * Bind to streaming service
     */
    fun bindService(service: RtspStreamingService) {
        streamingService = service
        _isServiceBound.value = true
        
        // Collect service flows
        viewModelScope.launch {
            service.getStreamingState().collect { state ->
                _streamingState.value = state
            }
        }
        viewModelScope.launch {
            service.getConnectedClients().collect { clients ->
                _connectedClients.value = clients
            }
        }
        viewModelScope.launch {
            service.getStreamingStats().collect { stats ->
                _streamingStats.value = stats
            }
        }
        viewModelScope.launch {
            service.getServerUrl().collect { url ->
                _serverUrl.value = url
            }
        }
        viewModelScope.launch {
            service.getServerUrls().collect { urls ->
                _serverUrls.value = urls
            }
        }
        viewModelScope.launch {
            service.getServerAddresses().collect { addresses ->
                _serverAddresses.value = addresses
            }
        }
    }
    
    /**
     * Unbind from service
     */
    fun unbindService() {
        streamingService = null
        _isServiceBound.value = false
    }
    
    /**
     * Get streaming service
     */
    fun getService(): RtspStreamingService? = streamingService
    
    /**
     * Update settings
     */
    fun updateSettings(newSettings: StreamingSettingsData) {
        viewModelScope.launch {
            settingsRepository.updateSettings(newSettings)
            streamingService?.updateSettings(newSettings)
        }
    }
    
    /**
     * Switch camera
     */
    fun switchCamera() {
        streamingService?.switchCamera()
    }
    
    /**
     * Toggle flash
     */
    fun toggleFlash() {
        val enabled = streamingService?.toggleFlash() ?: false
        _flashEnabled.value = enabled
    }
    
    /**
     * Set zoom level
     */
    fun setZoom(level: Float) {
        _zoomLevel.value = level
        streamingService?.setZoom(level)
    }
    
    /**
     * Check if streaming
     */
    fun isStreaming(): Boolean = streamingService?.isStreaming() ?: false
}
