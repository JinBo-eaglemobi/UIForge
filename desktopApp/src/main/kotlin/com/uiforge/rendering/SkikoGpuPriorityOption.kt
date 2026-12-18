package com.uiforge.rendering

enum class SkikoGpuPriorityOption(val propertyValue: String) {
    AUTO("auto"),
    INTEGRATED("integrated"),
    DISCRETE("discrete");

    companion object {
        fun fromPropertyValue(raw: String?): SkikoGpuPriorityOption {
            val norm = raw?.trim()?.lowercase() ?: return AUTO
            return entries.firstOrNull { it.propertyValue == norm } ?: AUTO
        }
    }
}
