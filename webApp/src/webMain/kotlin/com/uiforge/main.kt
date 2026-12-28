package com.uiforge

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import uiforge.composeapp.generated.resources.AlimamaShuHeiTi_Bold
import uiforge.composeapp.generated.resources.Res
import com.uiforge.utils.AppLogger
import com.uiforge.utils.getPlatformLogDirectory

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val platform = getPlatform()
    AppLogger.d(
        "Startup",
        "Web 启动信息: platform=${platform.name}, runDir=$runDir, appDir=$appDir, userHomePath=$userHomePath, logDir=${getPlatformLogDirectory()}"
    )

    ComposeViewport {
        WithFontResourcesLoaded(Res.font.AlimamaShuHeiTi_Bold) {
            App()
        }
    }
}
