package com.example.camera_rtsp.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.camera_rtsp.data.*
import com.example.camera_rtsp.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val streamingState by viewModel.streamingState.collectAsState()
    val serverUrl by viewModel.serverUrl.collectAsState()
    
    // Local state for editing
    var localSettings by remember(settings) { mutableStateOf(settings) }
    var hasChanges by remember { mutableStateOf(false) }
    
    // 省电模式状态
    var isPowerSaveMode by remember { mutableStateOf(false) }
    
    // Check if streaming (disable some settings while streaming)
    val isStreaming = streamingState is com.example.camera_rtsp.rtsp.StreamingState.Streaming
    
    // 省电模式：降低亮度
    DisposableEffect(isPowerSaveMode) {
        val activity = context as? Activity
        val window = activity?.window
        val originalBrightness = window?.attributes?.screenBrightness ?: -1f
        
        if (isPowerSaveMode && window != null) {
            val params = window.attributes
            params.screenBrightness = 0.01f // 最低亮度
            window.attributes = params
        }
        
        onDispose {
            if (window != null && originalBrightness >= 0) {
                val params = window.attributes
                params.screenBrightness = originalBrightness
                window.attributes = params
            } else if (window != null) {
                val params = window.attributes
                params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = params
            }
        }
    }
    
    // 省电模式全屏覆盖
    if (isPowerSaveMode) {
        PowerSaveModeOverlay(
            onExitPowerSaveMode = { isPowerSaveMode = false }
        )
        return
    }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (hasChanges) {
                        TextButton(
                            onClick = {
                                viewModel.updateSettings(localSettings)
                                hasChanges = false
                            }
                        ) {
                            Text("保存")
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
        ) {
            if (isStreaming) {
                // Warning when streaming
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "正在推流中，部分设置无法修改",
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
            
            // RTSP Server URL Display
            SettingsSection(title = "RTSP 地址", icon = Icons.Default.Link) {
                val displayUrl = serverUrl ?: "rtsp://<IP>:${localSettings.serverPort}${localSettings.serverPath}"
                val urlStatus = if (isStreaming) "正在推流" else "未启动"
                
                Surface(
                    color = if (isStreaming) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isStreaming) Icons.Default.CheckCircle else Icons.Default.Info,
                                contentDescription = null,
                                tint = if (isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = urlStatus,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = displayUrl,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isStreaming) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("RTSP URL", displayUrl)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(context, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("复制地址")
                        }
                    }
                }
            }
            
            HorizontalDivider()
            
            // Video Settings
            SettingsSection(title = "视频设置", icon = Icons.Default.Videocam) {
                // Video Codec
                DropdownSettingItem(
                    title = "视频编码",
                    subtitle = localSettings.videoCodec.displayName,
                    options = VideoCodec.entries.map { it.displayName },
                    selectedIndex = VideoCodec.entries.indexOf(localSettings.videoCodec),
                    onSelect = { index ->
                        localSettings = localSettings.copy(videoCodec = VideoCodec.entries[index])
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                // Resolution
                DropdownSettingItem(
                    title = "分辨率",
                    subtitle = localSettings.resolution.displayName,
                    options = VideoResolution.entries.map { it.displayName },
                    selectedIndex = VideoResolution.entries.indexOf(localSettings.resolution),
                    onSelect = { index ->
                        localSettings = localSettings.copy(resolution = VideoResolution.entries[index])
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                // Frame Rate
                SliderSettingItem(
                    title = "帧率",
                    value = localSettings.frameRate.toFloat(),
                    valueRange = 15f..60f,
                    steps = 8,
                    valueLabel = "${localSettings.frameRate} fps",
                    onValueChange = { value ->
                        localSettings = localSettings.copy(frameRate = value.toInt())
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                // Video Bitrate
                SliderSettingItem(
                    title = "视频码率",
                    value = localSettings.videoBitrate.toFloat(),
                    valueRange = 1000f..50000f,
                    steps = 48,
                    valueLabel = "${localSettings.videoBitrate} kbps",
                    onValueChange = { value ->
                        localSettings = localSettings.copy(videoBitrate = value.toInt())
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                // I-Frame Interval
                SliderSettingItem(
                    title = "关键帧间隔",
                    value = localSettings.iFrameInterval.toFloat(),
                    valueRange = 1f..10f,
                    steps = 8,
                    valueLabel = "${localSettings.iFrameInterval} 秒",
                    onValueChange = { value ->
                        localSettings = localSettings.copy(iFrameInterval = value.toInt())
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                // Camera Facing
                DropdownSettingItem(
                    title = "摄像头",
                    subtitle = localSettings.cameraFacing.displayName,
                    options = CameraFacing.entries.map { it.displayName },
                    selectedIndex = CameraFacing.entries.indexOf(localSettings.cameraFacing),
                    onSelect = { index ->
                        localSettings = localSettings.copy(cameraFacing = CameraFacing.entries[index])
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                // Camera Rotation
                DropdownSettingItem(
                    title = "画面旋转",
                    subtitle = localSettings.cameraRotation.displayName,
                    options = CameraRotation.entries.map { it.displayName },
                    selectedIndex = CameraRotation.entries.indexOf(localSettings.cameraRotation),
                    onSelect = { index ->
                        localSettings = localSettings.copy(cameraRotation = CameraRotation.entries[index])
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
            }
            
            HorizontalDivider()
            
            // Audio Settings
            SettingsSection(title = "音频设置", icon = Icons.Default.Mic) {
                // Audio Enabled
                SwitchSettingItem(
                    title = "启用音频",
                    subtitle = if (localSettings.audioEnabled) "已启用" else "已禁用",
                    checked = localSettings.audioEnabled,
                    onCheckedChange = { checked ->
                        localSettings = localSettings.copy(audioEnabled = checked)
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                if (localSettings.audioEnabled) {
                    // Audio Codec
                    DropdownSettingItem(
                        title = "音频编码",
                        subtitle = localSettings.audioCodec.displayName,
                        options = AudioCodec.entries.map { it.displayName },
                        selectedIndex = AudioCodec.entries.indexOf(localSettings.audioCodec),
                        onSelect = { index ->
                            localSettings = localSettings.copy(audioCodec = AudioCodec.entries[index])
                            hasChanges = true
                        },
                        enabled = !isStreaming
                    )
                    
                    // Sample Rate
                    DropdownSettingItem(
                        title = "采样率",
                        subtitle = "${localSettings.audioSampleRate} Hz",
                        options = listOf("22050 Hz", "44100 Hz", "48000 Hz"),
                        selectedIndex = when (localSettings.audioSampleRate) {
                            22050 -> 0
                            44100 -> 1
                            48000 -> 2
                            else -> 1
                        },
                        onSelect = { index ->
                            val sampleRate = when (index) {
                                0 -> 22050
                                1 -> 44100
                                2 -> 48000
                                else -> 44100
                            }
                            localSettings = localSettings.copy(audioSampleRate = sampleRate)
                            hasChanges = true
                        },
                        enabled = !isStreaming
                    )
                    
                    // Stereo
                    SwitchSettingItem(
                        title = "立体声",
                        subtitle = if (localSettings.audioStereo) "立体声" else "单声道",
                        checked = localSettings.audioStereo,
                        onCheckedChange = { checked ->
                            localSettings = localSettings.copy(audioStereo = checked)
                            hasChanges = true
                        },
                        enabled = !isStreaming
                    )
                    
                    // Audio Bitrate
                    SliderSettingItem(
                        title = "音频码率",
                        value = localSettings.audioBitrate.toFloat(),
                        valueRange = 64f..320f,
                        steps = 7,
                        valueLabel = "${localSettings.audioBitrate} kbps",
                        onValueChange = { value ->
                            localSettings = localSettings.copy(audioBitrate = value.toInt())
                            hasChanges = true
                        },
                        enabled = !isStreaming
                    )
                    
                    // Echo Canceler
                    SwitchSettingItem(
                        title = "回声消除",
                        subtitle = if (localSettings.echoCanceler) "已启用" else "已禁用",
                        checked = localSettings.echoCanceler,
                        onCheckedChange = { checked ->
                            localSettings = localSettings.copy(echoCanceler = checked)
                            hasChanges = true
                        },
                        enabled = !isStreaming
                    )
                    
                    // Noise Suppressor
                    SwitchSettingItem(
                        title = "噪声抑制",
                        subtitle = if (localSettings.noiseSuppressor) "已启用" else "已禁用",
                        checked = localSettings.noiseSuppressor,
                        onCheckedChange = { checked ->
                            localSettings = localSettings.copy(noiseSuppressor = checked)
                            hasChanges = true
                        },
                        enabled = !isStreaming
                    )
                }
            }
            
            HorizontalDivider()
            
            // Server Settings
            SettingsSection(title = "服务器设置", icon = Icons.Default.Dns) {
                // Server Port
                var portText by remember(localSettings.serverPort) { 
                    mutableStateOf(localSettings.serverPort.toString()) 
                }
                
                TextFieldSettingItem(
                    title = "端口",
                    value = portText,
                    onValueChange = { value ->
                        // 允许输入数字和空字符串
                        if (value.isEmpty() || value.all { it.isDigit() }) {
                            portText = value
                            // 只有当输入是有效端口时才更新设置
                            value.toIntOrNull()?.let { port ->
                                if (port in 0..65535) {
                                    localSettings = localSettings.copy(serverPort = port)
                                    hasChanges = true
                                }
                            }
                        }
                    },
                    keyboardType = KeyboardType.Number,
                    enabled = !isStreaming,
                    isError = portText.isNotEmpty() && 
                             (portText.toIntOrNull()?.let { it !in 0..65535 } ?: true),
                    supportingText = if (portText.isNotEmpty() && 
                                       (portText.toIntOrNull()?.let { it !in 0..65535 } ?: true)) {
                        "端口范围: 0-65535"
                    } else if (portText.toIntOrNull()?.let { it in 1..1023 } == true) {
                        "系统端口 (1-1023) 可能需要特殊权限"
                    } else null
                )
                
                // Server Path
                TextFieldSettingItem(
                    title = "路径",
                    value = localSettings.serverPath,
                    onValueChange = { value ->
                        localSettings = localSettings.copy(serverPath = value)
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                // Authentication
                SwitchSettingItem(
                    title = "启用认证",
                    subtitle = if (localSettings.authEnabled) "需要用户名和密码" else "无需认证",
                    checked = localSettings.authEnabled,
                    onCheckedChange = { checked ->
                        localSettings = localSettings.copy(authEnabled = checked)
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                if (localSettings.authEnabled) {
                    // Username
                    TextFieldSettingItem(
                        title = "用户名",
                        value = localSettings.username,
                        onValueChange = { value ->
                            localSettings = localSettings.copy(username = value)
                            hasChanges = true
                        },
                        enabled = !isStreaming
                    )
                    
                    // Password
                    TextFieldSettingItem(
                        title = "密码",
                        value = localSettings.password,
                        onValueChange = { value ->
                            localSettings = localSettings.copy(password = value)
                            hasChanges = true
                        },
                        isPassword = true,
                        enabled = !isStreaming
                    )
                }
            }
            
            HorizontalDivider()
            
            // Advanced Settings
            SettingsSection(title = "高级设置", icon = Icons.Default.Tune) {
                // Power Save Mode
                ListItem(
                    headlineContent = { Text("省电模式") },
                    supportingContent = { Text("降低亮度，黑色蒙版覆盖屏幕") },
                    trailingContent = {
                        Button(
                            onClick = { isPowerSaveMode = true }
                        ) {
                            Text("进入")
                        }
                    },
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                
                // Adaptive Bitrate
                SwitchSettingItem(
                    title = "自适应码率",
                    subtitle = "根据网络状况自动调整码率",
                    checked = localSettings.adaptiveBitrate,
                    onCheckedChange = { checked ->
                        localSettings = localSettings.copy(adaptiveBitrate = checked)
                        hasChanges = true
                    }
                )
                
                // Hardware Rotation
                SwitchSettingItem(
                    title = "硬件旋转",
                    subtitle = "使用硬件进行视频旋转",
                    checked = localSettings.hardwareRotation,
                    onCheckedChange = { checked ->
                        localSettings = localSettings.copy(hardwareRotation = checked)
                        hasChanges = true
                    },
                    enabled = !isStreaming
                )
                
                // Keep Screen On
                SwitchSettingItem(
                    title = "保持屏幕常亮",
                    subtitle = "推流时防止屏幕关闭",
                    checked = localSettings.keepScreenOn,
                    onCheckedChange = { checked ->
                        localSettings = localSettings.copy(keepScreenOn = checked)
                        hasChanges = true
                    }
                )
            }
            
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        content()
    }
}

@Composable
private fun SwitchSettingItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled
            )
        },
        modifier = Modifier.padding(horizontal = 8.dp)
    )
}

@Composable
private fun DropdownSettingItem(
    title: String,
    subtitle: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Box {
                TextButton(
                    onClick = { if (enabled) expanded = true },
                    enabled = enabled
                ) {
                    Text(options.getOrElse(selectedIndex) { "" })
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    options.forEachIndexed { index, option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = {
                                onSelect(index)
                                expanded = false
                            }
                        )
                    }
                }
            }
        },
        modifier = Modifier.padding(horizontal = 8.dp)
    )
}

@Composable
private fun SliderSettingItem(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
    enabled: Boolean = true
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(valueLabel, style = MaterialTheme.typography.bodyMedium)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled
        )
    }
}

@Composable
private fun TextFieldSettingItem(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null
) {
    var passwordVisible by remember { mutableStateOf(false) }
    
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(title) },
        enabled = enabled,
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (isPassword && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        supportingText = supportingText?.let { { Text(it) } },
        trailingIcon = if (isPassword) {
            {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (passwordVisible) "隐藏密码" else "显示密码"
                    )
                }
            }
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp)
    )
}

/**
 * 省电模式全屏覆盖层
 * 黑色蒙版覆盖整个屏幕，双击退出
 */
@Composable
private fun PowerSaveModeOverlay(
    onExitPowerSaveMode: () -> Unit
) {
    var lastTapTime by remember { mutableStateOf(0L) }
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        val currentTime = System.currentTimeMillis()
                        if (currentTime - lastTapTime < 300) {
                            // 双击检测：两次点击间隔小于 300ms
                            onExitPowerSaveMode()
                        }
                        lastTapTime = currentTime
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = Icons.Default.BatterySaver,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.3f),
                modifier = Modifier.size(64.dp)
            )
            Text(
                text = "省电模式",
                color = Color.White.copy(alpha = 0.3f),
                fontSize = 18.sp
            )
            Text(
                text = "双击屏幕退出",
                color = Color.White.copy(alpha = 0.2f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}
