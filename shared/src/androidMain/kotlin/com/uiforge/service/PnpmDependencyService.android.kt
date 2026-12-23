package com.uiforge.service

import com.uiforge.model.gameproject.PnpmDependencyStatus

actual fun createPnpmDependencyService(): PnpmDependencyService = object : PnpmDependencyService {
    override suspend fun checkDependencies(projectDir: String): List<PnpmDependencyStatus> = emptyList()
    override suspend fun installDependencies(
        projectDir: String,
        onLog: (String) -> Unit,
        githubToken: String?
    ): String = "Android 暂不支持 pnpm 安装"
}
