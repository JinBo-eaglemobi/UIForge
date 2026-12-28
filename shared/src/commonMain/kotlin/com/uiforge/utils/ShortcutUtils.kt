package com.uiforge.utils

import androidx.compose.ui.input.key.*
import com.uiforge.model.app.ShortcutAction
import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs

/**
 * 快捷键工具类，用于判断按键事件是否匹配快捷键配置与规范化
 */
object ShortcutUtils {

    /**
     * 判断按键事件是否匹配给定的快捷键组合字符串 (如 "Ctrl+S", "Delete")
     */
    fun isMatch(event: KeyEvent, shortcut: String): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (shortcut.isBlank()) return false

        val parts = shortcut.split("+").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return false

        val hasCtrl = parts.any { it == "ctrl" || it == "cmd" || it == "meta" }
        val hasAlt = parts.any { it == "alt" }
        val hasShift = parts.any { it == "shift" }
        val nonModifiers = parts.filter { it !in setOf("ctrl", "cmd", "meta", "alt", "shift") }
        if (nonModifiers.isEmpty()) return false
        val keyPart = nonModifiers.last()

        // 兼容 Mac 的 Cmd 键 (Meta)
        val isCtrl = event.isCtrlPressed || event.isMetaPressed
        val isAlt = event.isAltPressed
        val isShift = event.isShiftPressed

        if (isCtrl != hasCtrl) return false
        if (isAlt != hasAlt) return false
        if (isShift != hasShift) return false

        val isKeyMatch = when (keyPart) {
            "a" -> event.key == Key.A
            "b" -> event.key == Key.B
            "c" -> event.key == Key.C
            "d" -> event.key == Key.D
            "e" -> event.key == Key.E
            "f" -> event.key == Key.F
            "g" -> event.key == Key.G
            "h" -> event.key == Key.H
            "i" -> event.key == Key.I
            "j" -> event.key == Key.J
            "k" -> event.key == Key.K
            "l" -> event.key == Key.L
            "m" -> event.key == Key.M
            "n" -> event.key == Key.N
            "o" -> event.key == Key.O
            "p" -> event.key == Key.P
            "q" -> event.key == Key.Q
            "r" -> event.key == Key.R
            "s" -> event.key == Key.S
            "t" -> event.key == Key.T
            "u" -> event.key == Key.U
            "v" -> event.key == Key.V
            "w" -> event.key == Key.W
            "x" -> event.key == Key.X
            "y" -> event.key == Key.Y
            "z" -> event.key == Key.Z
            "0" -> event.key == Key.Zero || event.key == Key.NumPad0
            "1" -> event.key == Key.One || event.key == Key.NumPad1
            "2" -> event.key == Key.Two || event.key == Key.NumPad2
            "3" -> event.key == Key.Three || event.key == Key.NumPad3
            "4" -> event.key == Key.Four || event.key == Key.NumPad4
            "5" -> event.key == Key.Five || event.key == Key.NumPad5
            "6" -> event.key == Key.Six || event.key == Key.NumPad6
            "7" -> event.key == Key.Seven || event.key == Key.NumPad7
            "8" -> event.key == Key.Eight || event.key == Key.NumPad8
            "9" -> event.key == Key.Nine || event.key == Key.NumPad9
            "f1" -> event.key == Key.F1
            "f2" -> event.key == Key.F2
            "f3" -> event.key == Key.F3
            "f4" -> event.key == Key.F4
            "f5" -> event.key == Key.F5
            "f6" -> event.key == Key.F6
            "f7" -> event.key == Key.F7
            "f8" -> event.key == Key.F8
            "f9" -> event.key == Key.F9
            "f10" -> event.key == Key.F10
            "f11" -> event.key == Key.F11
            "f12" -> event.key == Key.F12
            "up" -> event.key == Key.DirectionUp
            "down" -> event.key == Key.DirectionDown
            "left" -> event.key == Key.DirectionLeft
            "right" -> event.key == Key.DirectionRight
            "delete" -> {
                val isMac = hostOs.isMacOS || hostOs == OS.Ios
                if (isMac) event.key == Key.Delete || event.key == Key.Backspace else event.key == Key.Delete
            }
            "backspace" -> event.key == Key.Backspace
            "enter" -> event.key == Key.Enter || event.key == Key.NumPadEnter
            "escape", "esc" -> event.key == Key.Escape
            "space", "spacebar" -> event.key == Key.Spacebar
            "tab" -> event.key == Key.Tab
            else -> false
        }

        if (isKeyMatch) {
            AppLogger.d("ShortcutUtils", "✅ 快捷键匹配成功: $shortcut")
        }

        return isKeyMatch
    }

    /**
     * 判断按键事件是否匹配主要快捷键或备选快捷键
     */
    fun isMatchAction(
        event: KeyEvent,
        primaryKey: String,
        fallbackKeys: List<String> = emptyList()
    ): Boolean {
        if (isMatch(event, primaryKey)) return true
        for (fallback in fallbackKeys) {
            if (isMatch(event, fallback)) return true
        }
        return false
    }

    /**
     * 去空格、按 Ctrl+Alt+Shift+<Key> 顺序规范化格式（如 "ctrl+shift+z" -> "Ctrl+Shift+Z"，空串返回 ""）
     */
    fun normalizeShortcut(shortcut: String): String {
        if (shortcut.isBlank()) return ""

        val rawParts = shortcut.split("+").map { it.trim() }.filter { it.isNotEmpty() }
        if (rawParts.isEmpty()) return ""

        val hasCtrl = rawParts.any { it.equals("ctrl", ignoreCase = true) || it.equals("cmd", ignoreCase = true) || it.equals("meta", ignoreCase = true) }
        val hasAlt = rawParts.any { it.equals("alt", ignoreCase = true) }
        val hasShift = rawParts.any { it.equals("shift", ignoreCase = true) }

        val modifierKeywords = setOf("ctrl", "cmd", "meta", "alt", "shift")
        val nonModifiers = rawParts.filter { it.lowercase() !in modifierKeywords }

        val formattedKey = if (nonModifiers.isNotEmpty()) {
            formatKeyName(nonModifiers.last())
        } else {
            ""
        }

        val result = mutableListOf<String>()
        if (hasCtrl) result.add("Ctrl")
        if (hasAlt) result.add("Alt")
        if (hasShift) result.add("Shift")
        if (formattedKey.isNotEmpty()) result.add(formattedKey)

        return result.joinToString("+")
    }

    /**
     * 查找规范化后与 shortcut 相同的其他 ShortcutAction
     */
    fun findConflicts(
        action: ShortcutAction,
        shortcut: String,
        globalShortcuts: Map<ShortcutAction, String>
    ): List<ShortcutAction> {
        val targetNormalized = normalizeShortcut(shortcut)
        if (targetNormalized.isBlank()) return emptyList()

        return ShortcutAction.entries.filter { otherAction ->
            if (otherAction == action) return@filter false
            val otherShortcut = globalShortcuts[otherAction] ?: otherAction.defaultKey
            normalizeShortcut(otherShortcut) == targetNormalized
        }
    }

    private fun formatKeyName(raw: String): String {
        val lower = raw.lowercase()
        return when (lower) {
            "esc", "escape" -> "Escape"
            "space", "spacebar" -> "Space"
            "up" -> "Up"
            "down" -> "Down"
            "left" -> "Left"
            "right" -> "Right"
            "delete" -> "Delete"
            "backspace" -> "Backspace"
            "enter" -> "Enter"
            "tab" -> "Tab"
            else -> {
                if (lower.startsWith("f") && lower.length in 2..3 && lower.substring(1).all { it.isDigit() }) {
                    "F" + lower.substring(1)
                } else if (lower.length == 1) {
                    lower.uppercase()
                } else {
                    lower.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                }
            }
        }
    }
}
