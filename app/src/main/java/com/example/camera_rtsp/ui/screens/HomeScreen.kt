package com.example.camera_rtsp.ui.screens

import android.Manifest
import android.content.Context
import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.camera_rtsp.rtsp.StreamingState
import com.example.camera_rtsp.service.RtspStreamingService
import com.example.camera_rtsp.viewmodel.MainViewModel

/**
 * HomeScreen - 主界面
 * 
 * 架构设计（Context 模式）：
 * - 推流由 Service 在后台管理，完全不依赖 UI
 * - Context 模式下不显示本地预览，只显示推流状态
 * - 页面切换时推流持续运行，完全不中断
 */
@Composable
fun HomeScreen(
    viewModel: MainViewModel = viewModel(),
    onNavigateToSettings: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val streamingState by viewModel.streamingState.collectAsState()
    val connectedClients by viewModel.connectedClients.collectAsState()
    val streamingStats by viewModel.streamingStats.collectAsState()
    val serverUrl by viewModel.serverUrl.collectAsState()
    val serverUrls by viewModel.serverUrls.collectAsState()
    val serverAddresses by viewModel.serverAddresses.collectAsState()
    val zoomLevel by viewModel.zoomLevel.collectAsState()
    val isServiceBound by viewModel.isServiceBound.collectAsState()
    
    var hasPermissions by remember { mutableStateOf(false) }
    
    // Permission launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasPermissions = permissions.values.all { it }
    }
    
    // Request permissions on first launch
    LaunchedEffect(Unit) {
        val permissions = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }
    
    // 注意：屏幕常亮已在 MainActivity 中全局设置，这里不再单独处理
    // 避免页面切换时 onDispose 清除 FLAG_KEEP_SCREEN_ON
    
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 主内容区域
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // Context 模式下显示状态信息而不是预览
            StreamingStatusDisplay(
                streamingState = streamingState,
                serverUrl = serverUrl,
                serverAddresses = serverAddresses,
                connectedClients = connectedClients.size,
                streamingStats = streamingStats,
                modifier = Modifier.fillMaxSize()
            )
            
            // Top overlay - Status info
            TopStatusBar(
                streamingState = streamingState,
                serverUrl = serverUrl,
                clientCount = connectedClients.size,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            )
            
            // Bottom overlay - Controls
            BottomControlBar(
                streamingState = streamingState,
                stats = streamingStats,
                zoomLevel = zoomLevel,
                onStartStop = {
                    val service = viewModel.getService()
                    Log.d("HomeScreen", "onStartStop: service=$service, isServiceBound=$isServiceBound")
                    if (service != null) {
                        if (streamingState is StreamingState.Streaming) {
                            Log.d("HomeScreen", "Stopping streaming")
                            service.stopStreaming()
                            RtspStreamingService.stopService(context)
                        } else {
                            Log.d("HomeScreen", "Starting streaming (Context mode)")
                            RtspStreamingService.startService(context)
                            // Context 模式：不需要 OpenGlView
                            service.initializeStreaming(settings)
                            service.startStreaming()
                        }
                    } else {
                        Log.w("HomeScreen", "Cannot start: service is null")
                    }
                },
                onSwitchCamera = { viewModel.switchCamera() },
                onToggleFlash = { viewModel.toggleFlash() },
                onZoomChange = { viewModel.setZoom(it) },
                onSettings = onNavigateToSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            )
            
            // No permission overlay
            if (!hasPermissions) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.8f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(64.dp)
                        )
                        Text(
                            text = "需要摄像头和麦克风权限",
                            color = Color.White,
                            fontSize = 18.sp
                        )
                        Button(
                            onClick = {
                                val permissions = mutableListOf(
                                    Manifest.permission.CAMERA,
                                    Manifest.permission.RECORD_AUDIO
                                )
                                permissionLauncher.launch(permissions.toTypedArray())
                            }
                        ) {
                            Text("授予权限")
                        }
                    }
                }
            }
        }
    }
}

/**
 * 推流状态显示组件
 * Context 模式下用于替代预览画面
 */
@Composable
private fun StreamingStatusDisplay(
    streamingState: StreamingState,
    serverUrl: String?,
    serverAddresses: List<com.example.camera_rtsp.rtsp.AddressInfo> = emptyList(),
    connectedClients: Int,
    streamingStats: com.example.camera_rtsp.rtsp.StreamingStats,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    
    Box(
        modifier = modifier.background(Color(0xFF1A1A1A)),
        contentAlignment = Alignment.Center
    ) {
        when (streamingState) {
            is StreamingState.Streaming -> {
                // 推流中显示状态
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    // 推流指示器
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .clip(CircleShape)
                            .background(Color.Red.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = null,
                            tint = Color.Red,
                            modifier = Modifier.size(56.dp)
                        )
                    }
                    
                    Text(
                        text = "正在推流",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    
                    // RTSP 地址列表 (带类型标注)
                    if (serverAddresses.isNotEmpty()) {
                        Surface(
                            color = Color.White.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp)
                            ) {
                                // 标题行
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "RTSP 地址",
                                        color = Color.White.copy(alpha = 0.6f),
                                        fontSize = 12.sp
                                    )
                                    // 一键复制所有地址按钮
                                    TextButton(
                                        onClick = {
                                            val allUrls = serverAddresses.joinToString("\n") { it.url }
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            val clip = android.content.ClipData.newPlainText("All RTSP URLs", allUrls)
                                            clipboard.setPrimaryClip(clip)
                                            android.widget.Toast.makeText(context, "已复制全部 ${serverAddresses.size} 个地址", android.widget.Toast.LENGTH_SHORT).show()
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.8f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "复制全部",
                                            color = Color.White.copy(alpha = 0.8f),
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                                
                                Spacer(modifier = Modifier.height(8.dp))
                                
                                // 地址列表
                                serverAddresses.forEachIndexed { index, addressInfo ->
                                    val typeColor = when (addressInfo.type) {
                                        com.example.camera_rtsp.rtsp.AddressType.IPV4 -> Color.Green
                                        com.example.camera_rtsp.rtsp.AddressType.MOBILE -> Color(0xFFFF9800) // Orange
                                        com.example.camera_rtsp.rtsp.AddressType.WIFI -> Color.Cyan
                                        com.example.camera_rtsp.rtsp.AddressType.OTHER_IPV6 -> Color.Magenta
                                    }
                                    
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                val clip = android.content.ClipData.newPlainText("RTSP URL", addressInfo.url)
                                                clipboard.setPrimaryClip(clip)
                                                android.widget.Toast.makeText(context, "已复制 ${addressInfo.type.displayName} 地址", android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                            .padding(vertical = 6.dp)
                                    ) {
                                        // 类型标签
                                        Surface(
                                            color = typeColor.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = addressInfo.type.displayName,
                                                color = typeColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        // URL
                                        Text(
                                            text = addressInfo.url,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    
                                    if (index < serverAddresses.size - 1) {
                                        HorizontalDivider(
                                            color = Color.White.copy(alpha = 0.1f),
                                            modifier = Modifier.padding(vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else if (serverUrl != null) {
                        // 向后兼容：只有单个 URL
                        Surface(
                            color = Color.White.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "RTSP 地址",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 12.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = serverUrl,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    
                    // 统计信息
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(32.dp)
                    ) {
                        StatCard(
                            icon = Icons.Default.Person,
                            value = "$connectedClients",
                            label = "客户端"
                        )
                        StatCard(
                            icon = Icons.Default.Speed,
                            value = "${streamingStats.bitrate / 1000} kbps",
                            label = "码率"
                        )
                        StatCard(
                            icon = Icons.Default.Timer,
                            value = formatDuration(streamingStats.uptime),
                            label = "时长"
                        )
                    }
                    
                    // 提示信息
                    Text(
                        text = "页面切换不会中断推流",
                        color = Color.Green.copy(alpha = 0.8f),
                        fontSize = 14.sp
                    )
                }
            }
            is StreamingState.Preparing -> {
                // 准备中
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(64.dp)
                    )
                    Text(
                        text = "正在准备...",
                        color = Color.White,
                        fontSize = 18.sp
                    )
                }
            }
            is StreamingState.Error -> {
                // 错误状态
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Error,
                        contentDescription = null,
                        tint = Color.Red,
                        modifier = Modifier.size(64.dp)
                    )
                    Text(
                        text = "错误",
                        color = Color.Red,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = streamingState.message,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
            else -> {
                // 空闲状态
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(80.dp)
                    )
                    Text(
                        text = "点击下方按钮开始推流",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 16.sp
                    )
                    Text(
                        text = "Context 模式 - 后台推流",
                        color = Color.White.copy(alpha = 0.4f),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp
        )
    }
}

@Composable
private fun TopStatusBar(
    streamingState: StreamingState,
    serverUrl: String?,
    clientCount: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color.Black.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .statusBarsPadding()
        ) {
            // Status indicator
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Recording indicator
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(
                            when (streamingState) {
                                is StreamingState.Streaming -> Color.Red
                                is StreamingState.Preparing -> Color.Yellow
                                is StreamingState.Error -> Color.Red.copy(alpha = 0.5f)
                                else -> Color.Gray
                            }
                        )
                )
                
                Text(
                    text = when (streamingState) {
                        is StreamingState.Streaming -> "正在推流"
                        is StreamingState.Preparing -> "准备中..."
                        is StreamingState.Error -> "错误: ${streamingState.message}"
                        else -> "就绪"
                    },
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                
                Spacer(modifier = Modifier.weight(1f))
                
                // Client count
                if (streamingState is StreamingState.Streaming) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "$clientCount",
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomControlBar(
    streamingState: StreamingState,
    stats: com.example.camera_rtsp.rtsp.StreamingStats,
    zoomLevel: Float,
    onStartStop: () -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleFlash: () -> Unit,
    onZoomChange: (Float) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isStreaming = streamingState is StreamingState.Streaming
    
    Surface(
        modifier = modifier,
        color = Color.Black.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .navigationBarsPadding()
        ) {
            // Zoom slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ZoomOut,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Slider(
                    value = zoomLevel,
                    onValueChange = onZoomChange,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White
                    )
                )
                Icon(
                    imageVector = Icons.Default.ZoomIn,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // Control buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Flash button
                IconButton(
                    onClick = onToggleFlash,
                    enabled = isStreaming
                ) {
                    Icon(
                        imageVector = Icons.Default.FlashOn,
                        contentDescription = "闪光灯",
                        tint = if (isStreaming) Color.White else Color.Gray
                    )
                }
                
                // Switch camera button
                IconButton(
                    onClick = onSwitchCamera,
                    enabled = isStreaming
                ) {
                    Icon(
                        imageVector = Icons.Default.Cameraswitch,
                        contentDescription = "切换摄像头",
                        tint = if (isStreaming) Color.White else Color.Gray
                    )
                }
                
                // Start/Stop button
                FloatingActionButton(
                    onClick = onStartStop,
                    containerColor = if (isStreaming) Color.Red else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(72.dp)
                ) {
                    Icon(
                        imageVector = if (isStreaming) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (isStreaming) "停止" else "开始",
                        modifier = Modifier.size(36.dp)
                    )
                }
                
                // Placeholder for symmetry
                IconButton(onClick = {}, enabled = false) {
                    Spacer(modifier = Modifier.size(24.dp))
                }
                
                // Settings button
                IconButton(onClick = onSettings) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "设置",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp
        )
    }
}

private fun formatDuration(millis: Long): String {
    val seconds = (millis / 1000) % 60
    val minutes = (millis / (1000 * 60)) % 60
    val hours = millis / (1000 * 60 * 60)
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
