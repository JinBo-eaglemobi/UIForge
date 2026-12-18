package com.uiforge.rendering

enum class SkikoBufferingOption(val propertyValue: String) {
    DEFAULT("DEFAULT"),
    DOUBLE("DOUBLE"),
    TRIPLE("TRIPLE");

    companion object {
        fun fromPropertyValue(raw: String?): SkikoBufferingOption {
            val norm = raw?.trim()?.uppercase() ?: return DEFAULT
            return entries.firstOrNull { it.propertyValue == norm } ?: DEFAULT
        }
    }
}
