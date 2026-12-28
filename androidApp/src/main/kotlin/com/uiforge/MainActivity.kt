package com.uiforge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.uiforge.utils.AppLogger
import com.uiforge.utils.getPlatformLogDirectory

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        
        // 关键：初始化全局 Context 供 composeApp (共享模块) 调用
        initAndroidContext(this)

        val platform = getPlatform()
        AppLogger.d(
            "Startup",
            "Android 启动信息: platform=${platform.name}, runDir=$runDir, appDir=$appDir, userHomePath=$userHomePath, logDir=${getPlatformLogDirectory()}"
        )
        
        setContent {
            App()
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}