package com.translator.wechat

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.translator.wechat.service.TranslatorAccessibilityService
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.translator.wechat.service.FloatingWindowService
import com.translator.wechat.ui.main.HistoryScreen
import com.translator.wechat.ui.main.MainScreen
import com.translator.wechat.ui.main.SettingsScreen
import com.translator.wechat.ui.theme.TranslatorTheme

class MainActivity : ComponentActivity() {

    private var isServiceRunning = false
    private var pendingStartAfterAccessibility = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isServiceRunning = FloatingWindowService.isRunning
        setContent {
            TranslatorTheme {
                MainApp(
                    isServiceRunning = isServiceRunning,
                    onToggleService = { running ->
                        toggleFloatingService()
                        running
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (pendingStartAfterAccessibility && TranslatorAccessibilityService.isEnabled) {
            pendingStartAfterAccessibility = false
            if (Settings.canDrawOverlays(this)) {
                startFloatingService()
                recreate()
            }
        }
    }

    private fun toggleFloatingService() {
        if (isServiceRunning) {
            stopService(Intent(this, FloatingWindowService::class.java))
            isServiceRunning = false
        } else {
            if (!Settings.canDrawOverlays(this)) {
                requestOverlayPermission()
                return
            }
            if (!TranslatorAccessibilityService.isEnabled) {
                showAccessibilityGuide()
                return
            }
            startFloatingService()
        }
    }

    private fun showAccessibilityGuide() {
        AlertDialog.Builder(this)
            .setTitle("\u5f00\u542f\u65e0\u969c\u788d\u670d\u52a1")
            .setMessage(
                "\u4e3a\u4e86\u5728\u5fae\u4fe1\u4e2d\u62d6\u62fd\u53d6\u8bcd\u7ffb\u8bd1\uff0c\u9700\u8981\u5f00\u542f\u65e0\u969c\u788d\u670d\u52a1\u3002\n\n" +
                "\u64cd\u4f5c\u6b65\u9aa4\uff1a\n" +
                "1. \u70b9\u51fb\u300c\u53bb\u5f00\u542f\u300d\u8df3\u8f6c\u8bbe\u7f6e\n" +
                "2. \u627e\u5230\u300c\u5fae\u4fe1\u7ffb\u8bd1\u52a9\u624b\u300d\n" +
                "3. \u70b9\u51fb\u5f00\u542f\u5f00\u5173\n" +
                "4. \u8fd4\u56de\u672c\u5e94\u7528\uff0c\u81ea\u52a8\u542f\u52a8"
            )
            .setPositiveButton("\u53bb\u5f00\u542f") { _, _ ->
                pendingStartAfterAccessibility = true
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            }
            .setNegativeButton("\u8df3\u8fc7") { _, _ ->
                startFloatingService()
            }
            .show()
    }

    private fun startFloatingService() {
        requestAudioPermissionIfNeeded()
        val intent = Intent(this, FloatingWindowService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        isServiceRunning = true
        Toast.makeText(this, "悬浮翻译已启动", Toast.LENGTH_SHORT).show()
    }

    private fun requestAudioPermissionIfNeeded() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO_PERMISSION
            )
        }
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            if (Settings.canDrawOverlays(this)) {
                startFloatingService()
            } else {
                Toast.makeText(this, "需要悬浮窗权限才能使用", Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        private const val REQUEST_OVERLAY_PERMISSION = 1001
        private const val REQUEST_AUDIO_PERMISSION = 1002
    }
}

@Composable
fun MainApp(isServiceRunning: Boolean, onToggleService: (Boolean) -> Boolean) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var serviceState by remember { mutableStateOf(isServiceRunning) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = "首页") },
                    label = { Text("翻译") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = "历史") },
                    label = { Text("历史") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "设置") },
                    label = { Text("设置") }
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (selectedTab) {
                0 -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            if (serviceState) {
                                OutlinedButton(
                                    onClick = {
                                        onToggleService(false)
                                        serviceState = false
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text("关闭悬浮翻译", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        onToggleService(true)
                                        serviceState = true
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Home,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("启动悬浮翻译", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        MainScreen()
                    }
                }
                1 -> HistoryScreen()
                2 -> SettingsScreen()
            }
        }
    }
}
