package com.example.camera_rtsp.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "streaming_settings")

/**
 * Video codec options
 */
enum class VideoCodec(val displayName: String) {
    H264("H.264"),
    H265("H.265 (HEVC)")
}

/**
 * Audio codec options
 */
enum class AudioCodec(val displayName: String) {
    AAC("AAC"),
    G711("G.711"),
    OPUS("Opus")
}

/**
 * Video resolution presets
 * maxFps: 该分辨率下摄像头通常支持的最大帧率
 */
enum class VideoResolution(val width: Int, val height: Int, val displayName: String, val maxFps: Int) {
    RES_480P(640, 480, "480p (640x480)", 60),
    RES_720P(1280, 720, "720p (1280x720)", 60),
    RES_1080P(1920, 1080, "1080p (1920x1080)", 30),
    RES_1440P(2560, 1440, "1440p (2560x1440)", 30),
    RES_4K(3840, 2160, "4K (3840x2160)", 30)
}

/**
 * Camera facing options
 */
enum class CameraFacing(val displayName: String) {
    BACK("后置摄像头"),
    FRONT("前置摄像头")
}

/**
 * Camera rotation options
 */
enum class CameraRotation(val degrees: Int, val displayName: String) {
    ROTATION_0(0, "0° (正常)"),
    ROTATION_90(90, "90° (逆时针)"),
    ROTATION_180(180, "180° (倒置)"),
    ROTATION_270(270, "270° (顺时针)")
}

/**
 * Streaming settings data class
 */
data class StreamingSettingsData(
    // Video settings
    val videoCodec: VideoCodec = VideoCodec.H264,
    val resolution: VideoResolution = VideoResolution.RES_720P,
    val frameRate: Int = 30,
    val videoBitrate: Int = 4000, // kbps
    val iFrameInterval: Int = 2, // seconds
    val cameraFacing: CameraFacing = CameraFacing.BACK,
    val cameraRotation: CameraRotation = CameraRotation.ROTATION_0,
    
    // Audio settings
    val audioEnabled: Boolean = true,
    val audioCodec: AudioCodec = AudioCodec.AAC,
    val audioSampleRate: Int = 44100,
    val audioStereo: Boolean = true,
    val audioBitrate: Int = 128, // kbps
    val echoCanceler: Boolean = true,
    val noiseSuppressor: Boolean = true,
    
    // Server settings
    val serverPort: Int = 8554,
    // 注意: serverPath 仅用于显示，RTSP-Server 库使用固定路径
    val serverPath: String = "live",
    // 注意: 认证功能 RtspServerCamera2 未直接暴露接口，暂不支持
    val authEnabled: Boolean = false,
    val username: String = "",
    val password: String = "",
    
    // Advanced settings
    val adaptiveBitrate: Boolean = false,
    val hardwareRotation: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val keepScreenOn: Boolean = true
)

/**
 * DataStore keys
 */
object SettingsKeys {
    // Video
    val VIDEO_CODEC = stringPreferencesKey("video_codec")
    val RESOLUTION = stringPreferencesKey("resolution")
    val FRAME_RATE = intPreferencesKey("frame_rate")
    val VIDEO_BITRATE = intPreferencesKey("video_bitrate")
    val I_FRAME_INTERVAL = intPreferencesKey("i_frame_interval")
    val CAMERA_FACING = stringPreferencesKey("camera_facing")
    val CAMERA_ROTATION = stringPreferencesKey("camera_rotation")
    
    // Audio
    val AUDIO_ENABLED = booleanPreferencesKey("audio_enabled")
    val AUDIO_CODEC = stringPreferencesKey("audio_codec")
    val AUDIO_SAMPLE_RATE = intPreferencesKey("audio_sample_rate")
    val AUDIO_STEREO = booleanPreferencesKey("audio_stereo")
    val AUDIO_BITRATE = intPreferencesKey("audio_bitrate")
    val ECHO_CANCELER = booleanPreferencesKey("echo_canceler")
    val NOISE_SUPPRESSOR = booleanPreferencesKey("noise_suppressor")
    
    // Server
    val SERVER_PORT = intPreferencesKey("server_port")
    val SERVER_PATH = stringPreferencesKey("server_path")
    val AUTH_ENABLED = booleanPreferencesKey("auth_enabled")
    val USERNAME = stringPreferencesKey("username")
    val PASSWORD = stringPreferencesKey("password")
    
    // Advanced
    val ADAPTIVE_BITRATE = booleanPreferencesKey("adaptive_bitrate")
    val HARDWARE_ROTATION = booleanPreferencesKey("hardware_rotation")
    val AUTO_START_ON_BOOT = booleanPreferencesKey("auto_start_on_boot")
    val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
}

/**
 * Settings repository for managing streaming settings
 */
class SettingsRepository(private val context: Context) {
    
    val settingsFlow: Flow<StreamingSettingsData> = context.dataStore.data.map { preferences ->
        StreamingSettingsData(
            // Video
            videoCodec = preferences[SettingsKeys.VIDEO_CODEC]?.let { 
                VideoCodec.valueOf(it) 
            } ?: VideoCodec.H264,
            resolution = preferences[SettingsKeys.RESOLUTION]?.let { 
                VideoResolution.valueOf(it) 
            } ?: VideoResolution.RES_720P,
            frameRate = preferences[SettingsKeys.FRAME_RATE] ?: 30,
            videoBitrate = preferences[SettingsKeys.VIDEO_BITRATE] ?: 4000,
            iFrameInterval = preferences[SettingsKeys.I_FRAME_INTERVAL] ?: 2,
            cameraFacing = preferences[SettingsKeys.CAMERA_FACING]?.let { 
                CameraFacing.valueOf(it) 
            } ?: CameraFacing.BACK,
            cameraRotation = preferences[SettingsKeys.CAMERA_ROTATION]?.let { 
                CameraRotation.valueOf(it) 
            } ?: CameraRotation.ROTATION_0,
            
            // Audio
            audioEnabled = preferences[SettingsKeys.AUDIO_ENABLED] ?: true,
            audioCodec = preferences[SettingsKeys.AUDIO_CODEC]?.let { 
                AudioCodec.valueOf(it) 
            } ?: AudioCodec.AAC,
            audioSampleRate = preferences[SettingsKeys.AUDIO_SAMPLE_RATE] ?: 44100,
            audioStereo = preferences[SettingsKeys.AUDIO_STEREO] ?: true,
            audioBitrate = preferences[SettingsKeys.AUDIO_BITRATE] ?: 128,
            echoCanceler = preferences[SettingsKeys.ECHO_CANCELER] ?: true,
            noiseSuppressor = preferences[SettingsKeys.NOISE_SUPPRESSOR] ?: true,
            
            // Server
            serverPort = preferences[SettingsKeys.SERVER_PORT] ?: 8554,
            serverPath = preferences[SettingsKeys.SERVER_PATH] ?: "live",
            authEnabled = preferences[SettingsKeys.AUTH_ENABLED] ?: false,
            username = preferences[SettingsKeys.USERNAME] ?: "",
            password = preferences[SettingsKeys.PASSWORD] ?: "",
            
            // Advanced
            adaptiveBitrate = preferences[SettingsKeys.ADAPTIVE_BITRATE] ?: false,
            hardwareRotation = preferences[SettingsKeys.HARDWARE_ROTATION] ?: true,
            autoStartOnBoot = preferences[SettingsKeys.AUTO_START_ON_BOOT] ?: false,
            keepScreenOn = preferences[SettingsKeys.KEEP_SCREEN_ON] ?: true
        )
    }
    
    suspend fun updateSettings(settings: StreamingSettingsData) {
        context.dataStore.edit { preferences ->
            // Video
            preferences[SettingsKeys.VIDEO_CODEC] = settings.videoCodec.name
            preferences[SettingsKeys.RESOLUTION] = settings.resolution.name
            preferences[SettingsKeys.FRAME_RATE] = settings.frameRate
            preferences[SettingsKeys.VIDEO_BITRATE] = settings.videoBitrate
            preferences[SettingsKeys.I_FRAME_INTERVAL] = settings.iFrameInterval
            preferences[SettingsKeys.CAMERA_FACING] = settings.cameraFacing.name
            preferences[SettingsKeys.CAMERA_ROTATION] = settings.cameraRotation.name
            
            // Audio
            preferences[SettingsKeys.AUDIO_ENABLED] = settings.audioEnabled
            preferences[SettingsKeys.AUDIO_CODEC] = settings.audioCodec.name
            preferences[SettingsKeys.AUDIO_SAMPLE_RATE] = settings.audioSampleRate
            preferences[SettingsKeys.AUDIO_STEREO] = settings.audioStereo
            preferences[SettingsKeys.AUDIO_BITRATE] = settings.audioBitrate
            preferences[SettingsKeys.ECHO_CANCELER] = settings.echoCanceler
            preferences[SettingsKeys.NOISE_SUPPRESSOR] = settings.noiseSuppressor
            
            // Server
            preferences[SettingsKeys.SERVER_PORT] = settings.serverPort
            preferences[SettingsKeys.SERVER_PATH] = settings.serverPath
            preferences[SettingsKeys.AUTH_ENABLED] = settings.authEnabled
            preferences[SettingsKeys.USERNAME] = settings.username
            preferences[SettingsKeys.PASSWORD] = settings.password
            
            // Advanced
            preferences[SettingsKeys.ADAPTIVE_BITRATE] = settings.adaptiveBitrate
            preferences[SettingsKeys.HARDWARE_ROTATION] = settings.hardwareRotation
            preferences[SettingsKeys.AUTO_START_ON_BOOT] = settings.autoStartOnBoot
            preferences[SettingsKeys.KEEP_SCREEN_ON] = settings.keepScreenOn
        }
    }
    
    suspend fun <T> updateSetting(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { preferences ->
            preferences[key] = value
        }
    }
}
