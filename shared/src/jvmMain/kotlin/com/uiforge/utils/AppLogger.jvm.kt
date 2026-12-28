package com.uiforge.utils

import java.io.File

actual fun printToConsole(level: String, tag: String, message: String, throwable: Throwable?) {
    val out = if (level == "ERROR" || level == "WARN") System.err else System.out
    val thread = Thread.currentThread().name
    out.println("[$level] [$thread] $tag - $message")
    throwable?.printStackTrace(out)
}

actual fun getPlatformLogDirectory(): String {
    val logDir = File(com.uiforge.userHomePath, ".uiforge/logs")
    if (!logDir.exists()) {
        logDir.mkdirs()
    }
    return logDir.absolutePath
}
