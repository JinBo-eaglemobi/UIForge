package com.uiforge.rendering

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
    }
}
