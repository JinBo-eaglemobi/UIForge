package com.uiforge.rendering

import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs

enum class SkikoRenderApiOption(val propertyValue: String?) {
    AUTO(null),
    DIRECT3D("DIRECT3D"),
    OPENGL("OPENGL"),
    ANGLE("ANGLE"),
    METAL("METAL"),
    SOFTWARE_FAST("SOFTWARE_FAST"),
    SOFTWARE_COMPAT("SOFTWARE_COMPAT");

    companion object {
        fun fromPropertyValue(raw: String?): SkikoRenderApiOption {
            val norm = raw?.trim()?.uppercase() ?: return AUTO
            if (norm == "DIRECT_SOFTWARE") return SOFTWARE_FAST
            if (norm == "SOFTWARE") return SOFTWARE_COMPAT
            return entries.firstOrNull { it.propertyValue == norm } ?: AUTO
        }

        fun platformDefault(os: OS = hostOs): SkikoRenderApiOption = when (os) {
            OS.Windows -> DIRECT3D
            OS.MacOS -> METAL
            OS.Linux -> OPENGL
            else -> SOFTWARE_COMPAT
        }

        fun availableForCurrentOs(os: OS = hostOs): List<SkikoRenderApiOption> = when (os) {
            OS.Windows -> listOf(DIRECT3D, OPENGL, ANGLE, SOFTWARE_FAST, SOFTWARE_COMPAT)
            OS.MacOS -> listOf(METAL, OPENGL, SOFTWARE_COMPAT)
            OS.Linux -> listOf(OPENGL, SOFTWARE_FAST, SOFTWARE_COMPAT)
            else -> listOf(SOFTWARE_FAST, SOFTWARE_COMPAT)
        }

        fun resolveEffective(option: SkikoRenderApiOption, os: OS = hostOs): SkikoRenderApiOption =
            if (option == AUTO) platformDefault(os) else option
    }
}
