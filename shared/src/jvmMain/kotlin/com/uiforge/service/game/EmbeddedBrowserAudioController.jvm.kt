package com.uiforge.service.game

import com.uiforge.utils.AppLogger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.cef.browser.CefBrowser
import org.cef.browser.CefDevToolsClient
import org.cef.browser.CefFrame
import java.util.Locale

/**
 * 嵌入式 CEF 浏览器独立音频控制器。
 *
 * 专职负责游戏 HTML 预览及独立预览窗口在运行时对音频（Web Audio API 与 HTMLMediaElement）的透明拦截、
 * 音量调节、静音控制与全 Frame 生命周期实时同步：
 * 1. CDP 前置文档注入：通过进程内 CefDevToolsClient 异步注册 `Page.addScriptToEvaluateOnNewDocument`，
 *    确保新加载/导航页面在首行脚本执行前即可完成原型链劫持；
 * 2. 毫秒级运行时同步：通过全 Frame 遍历 (`executeJavaScript`) 实时下发音量/静音状态，具备双保险防首帧抢跑兜底；
 * 3. 页面内全源透明拦截：
 *    - Web Audio API：拦截 `AudioNode.prototype.connect/disconnect`，将主输出路由至受控 `masterGain`，
 *      并在音量变更时使用 15ms `setTargetAtTime` 平滑滤波杜绝爆音；
 *    - HTMLMediaElement：拦截 `<audio>`、`<video>` 原型属性及构造器/原型方法，分离业务音量与宿主增益；
 *    - 防双重衰减：自动标记进入 Web Audio 的媒体元素（`createMediaElementSource`），避免与标签音量重复衰减。
 */
internal class EmbeddedBrowserAudioController {

    private val lock = Any()
    private var desiredVolume: Float = 1f
    private var desiredMuted: Boolean = false
    private var detached: Boolean = false
    private var pageDomainEnabled: Boolean = false
    private var registeredScriptId: String? = null
    private var registrationSeq: Long = 0L

    companion object {
        private const val TAG = "EmbeddedBrowserAudioController"

        private const val INSTALL_SCRIPT_TEMPLATE = """(function(initVol, initMuted) {
    try {
        if (window.__uiforgeAudio && typeof window.__uiforgeAudio.apply === 'function') {
            window.__uiforgeAudio.apply(initVol, initMuted);
            return;
        }

        var hostVolume = (typeof initVol === 'number' && !isNaN(initVol)) ? Math.max(0, Math.min(1, initVol)) : 1.0;
        var hostMuted = Boolean(initMuted);

        function effectiveVolume() {
            return hostMuted ? 0 : hostVolume;
        }

        var routedMediaElements = new WeakSet();
        var mediaStateMap = new WeakMap();
        var trackedMediaElements = new WeakSet();
        var mediaElementRefs = [];

        var nativeVolumeDesc = null;
        var nativeMutedDesc = null;
        try {
            if (typeof HTMLMediaElement !== 'undefined' && HTMLMediaElement.prototype) {
                nativeVolumeDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'volume');
                nativeMutedDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'muted');
            }
        } catch (_) {}

        function getOrCreateMediaState(el) {
            var state = mediaStateMap.get(el);
            if (!state) {
                var uv = 1.0;
                var um = false;
                try {
                    if (nativeVolumeDesc && nativeVolumeDesc.get) {
                        uv = nativeVolumeDesc.get.call(el);
                    }
                } catch (_) {}
                try {
                    if (nativeMutedDesc && nativeMutedDesc.get) {
                        um = nativeMutedDesc.get.call(el);
                    }
                } catch (_) {}
                state = { userVolume: uv, userMuted: um };
                mediaStateMap.set(el, state);
            }
            return state;
        }

        function applyMediaElement(el) {
            if (!el) return;
            var state = getOrCreateMediaState(el);
            var isRouted = routedMediaElements.has(el);
            var eff = effectiveVolume();
            var actualVol = isRouted ? state.userVolume : Math.min(1, Math.max(0, state.userVolume * eff));
            var actualMuted = state.userMuted || hostMuted;

            try {
                if (nativeVolumeDesc && nativeVolumeDesc.set) {
                    nativeVolumeDesc.set.call(el, actualVol);
                }
            } catch (_) {}
            try {
                if (nativeMutedDesc && nativeMutedDesc.set) {
                    nativeMutedDesc.set.call(el, actualMuted);
                }
            } catch (_) {}
        }

        function trackMediaElement(el) {
            if (!el || !(el instanceof HTMLMediaElement)) return;
            getOrCreateMediaState(el);
            if (!trackedMediaElements.has(el)) {
                trackedMediaElements.add(el);
                if (typeof WeakRef !== 'undefined') {
                    mediaElementRefs.push(new WeakRef(el));
                }
            }
            applyMediaElement(el);
        }

        if (nativeVolumeDesc && nativeVolumeDesc.get && nativeVolumeDesc.set) {
            Object.defineProperty(HTMLMediaElement.prototype, 'volume', {
                get: function() {
                    var s = mediaStateMap.get(this);
                    if (s) return s.userVolume;
                    try {
                        return nativeVolumeDesc.get.call(this);
                    } catch (_) {
                        return 1.0;
                    }
                },
                set: function(val) {
                    var num = Number(val);
                    if (isNaN(num)) num = 0;
                    num = Math.min(1, Math.max(0, num));
                    var s = getOrCreateMediaState(this);
                    s.userVolume = num;
                    trackMediaElement(this);
                },
                configurable: true,
                enumerable: nativeVolumeDesc.enumerable
            });
        }

        if (nativeMutedDesc && nativeMutedDesc.get && nativeMutedDesc.set) {
            Object.defineProperty(HTMLMediaElement.prototype, 'muted', {
                get: function() {
                    var s = mediaStateMap.get(this);
                    if (s) return s.userMuted;
                    try {
                        return nativeMutedDesc.get.call(this);
                    } catch (_) {
                        return false;
                    }
                },
                set: function(val) {
                    var b = Boolean(val);
                    var s = getOrCreateMediaState(this);
                    s.userMuted = b;
                    trackMediaElement(this);
                },
                configurable: true,
                enumerable: nativeMutedDesc.enumerable
            });
        }

        if (typeof HTMLMediaElement !== 'undefined' && HTMLMediaElement.prototype) {
            var nativePlay = HTMLMediaElement.prototype.play;
            if (nativePlay) {
                HTMLMediaElement.prototype.play = function() {
                    trackMediaElement(this);
                    return nativePlay.apply(this, arguments);
                };
            }

            var nativeLoad = HTMLMediaElement.prototype.load;
            if (nativeLoad) {
                HTMLMediaElement.prototype.load = function() {
                    trackMediaElement(this);
                    return nativeLoad.apply(this, arguments);
                };
            }
        }

        if (typeof document !== 'undefined' && document.createElement) {
            var nativeCreateElement = document.createElement;
            document.createElement = function(tagName) {
                var el = nativeCreateElement.apply(this, arguments);
                if (el && typeof tagName === 'string') {
                    var tag = tagName.toLowerCase();
                    if (tag === 'audio' || tag === 'video') {
                        trackMediaElement(el);
                    }
                }
                return el;
            };
        }

        if (typeof window !== 'undefined' && window.Audio) {
            var NativeAudio = window.Audio;
            var AudioProxy = function() {
                var el = new (Function.prototype.bind.apply(NativeAudio, [null].concat(Array.prototype.slice.call(arguments))))();
                trackMediaElement(el);
                return el;
            };
            AudioProxy.prototype = NativeAudio.prototype;
            window.Audio = AudioProxy;
        }

        var masterGainMap = new WeakMap();
        var webAudioRecords = [];

        var nativeAudioNodeConnect = null;
        var nativeAudioNodeDisconnect = null;

        if (typeof AudioNode !== 'undefined' && AudioNode.prototype) {
            nativeAudioNodeConnect = AudioNode.prototype.connect;
            nativeAudioNodeDisconnect = AudioNode.prototype.disconnect;

            AudioNode.prototype.connect = function(dest) {
                var ctx = this.context;
                if (ctx && dest === ctx.destination) {
                    if (typeof OfflineAudioContext !== 'undefined' && ctx instanceof OfflineAudioContext) {
                        return nativeAudioNodeConnect.apply(this, arguments);
                    }
                    var mg = masterGainMap.get(ctx);
                    if (!mg) {
                        try {
                            mg = ctx.createGain();
                            mg.gain.value = effectiveVolume();
                            nativeAudioNodeConnect.call(mg, ctx.destination);
                            masterGainMap.set(ctx, mg);
                            if (typeof WeakRef !== 'undefined') {
                                webAudioRecords.push({
                                    ctxRef: new WeakRef(ctx),
                                    gainRef: new WeakRef(mg)
                                });
                            }
                        } catch (_) {}
                    }
                    if (mg && this !== mg) {
                        var args = Array.prototype.slice.call(arguments, 1);
                        nativeAudioNodeConnect.apply(this, [mg].concat(args));
                        return dest;
                    }
                }
                return nativeAudioNodeConnect.apply(this, arguments);
            };

            AudioNode.prototype.disconnect = function() {
                var ctx = this.context;
                if (ctx && arguments.length > 0 && arguments[0] === ctx.destination) {
                    var mg = masterGainMap.get(ctx);
                    if (mg && this !== mg) {
                        var args = Array.prototype.slice.call(arguments, 1);
                        return nativeAudioNodeDisconnect.apply(this, [mg].concat(args));
                    }
                }
                return nativeAudioNodeDisconnect.apply(this, arguments);
            };
        }

        function patchMediaElementSource(proto) {
            if (proto && proto.createMediaElementSource) {
                var nativeCmes = proto.createMediaElementSource;
                proto.createMediaElementSource = function(mediaEl) {
                    if (mediaEl && mediaEl instanceof HTMLMediaElement) {
                        routedMediaElements.add(mediaEl);
                        applyMediaElement(mediaEl);
                    }
                    return nativeCmes.apply(this, arguments);
                };
            }
        }

        if (typeof AudioContext !== 'undefined' && AudioContext.prototype) {
            patchMediaElementSource(AudioContext.prototype);
        }
        if (typeof webkitAudioContext !== 'undefined' && webkitAudioContext.prototype) {
            patchMediaElementSource(webkitAudioContext.prototype);
        }

        function syncWebAudio() {
            var eff = effectiveVolume();
            for (var i = webAudioRecords.length - 1; i >= 0; i--) {
                var record = webAudioRecords[i];
                var ctx = record.ctxRef ? record.ctxRef.deref() : null;
                var mg = record.gainRef ? record.gainRef.deref() : null;
                if (!ctx || !mg || ctx.state === 'closed') {
                    webAudioRecords.splice(i, 1);
                    continue;
                }
                try {
                    if (ctx.state === 'running' && typeof mg.gain.setTargetAtTime === 'function') {
                        mg.gain.setTargetAtTime(eff, ctx.currentTime, 0.015);
                    } else {
                        mg.gain.value = eff;
                    }
                } catch (_) {
                    try { mg.gain.value = eff; } catch (_) {}
                }
            }
        }

        function syncMediaElements() {
            if (typeof document !== 'undefined' && document.querySelectorAll) {
                try {
                    var existing = document.querySelectorAll('audio, video');
                    for (var i = 0; i < existing.length; i++) {
                        trackMediaElement(existing[i]);
                    }
                } catch (_) {}
            }

            for (var j = mediaElementRefs.length - 1; j >= 0; j--) {
                var ref = mediaElementRefs[j];
                var el = ref ? ref.deref() : null;
                if (!el) {
                    mediaElementRefs.splice(j, 1);
                    continue;
                }
                applyMediaElement(el);
            }
        }

        function applyAll(v, m) {
            if (typeof v === 'number' && !isNaN(v)) {
                hostVolume = Math.max(0, Math.min(1, v));
            }
            if (typeof m === 'boolean') {
                hostMuted = m;
            }
            syncWebAudio();
            syncMediaElements();
        }

        var api = {
            apply: function(v, m) {
                applyAll(v, m);
            },
            getState: function() {
                return {
                    volume: hostVolume,
                    muted: hostMuted,
                    effectiveVolume: effectiveVolume(),
                    webAudioCount: webAudioRecords.length,
                    mediaCount: mediaElementRefs.length
                };
            }
        };

        try {
            Object.defineProperty(window, '__uiforgeAudio', {
                value: api,
                writable: false,
                configurable: true,
                enumerable: false
            });
        } catch (_) {
            window.__uiforgeAudio = api;
        }

        applyAll(initVol, initMuted);
    } catch (_) {}
})(__INIT_VOL__, __INIT_MUTED__);"""
    }

    /**
     * 将音频控制器附加至指定的活跃浏览器实例，并立即应用给定的音量与静音状态。
     *
     * @param browser 活跃的 CEF 浏览器实例
     * @param volume 目标音量（0.0 ~ 1.0）
     * @param muted 是否静音
     */
    fun attach(browser: CefBrowser, volume: Float, muted: Boolean) {
        val normalizedVol = volume.coerceIn(0f, 1f)
        val seq: Long
        synchronized(lock) {
            detached = false
            desiredVolume = normalizedVol
            desiredMuted = muted
            registrationSeq++
            seq = registrationSeq
        }
        AppLogger.d(TAG, "附加音频控制器至浏览器: volume=$normalizedVol, muted=$muted, seq=$seq")
        ensurePageDomainAndRegisterScript(browser, normalizedVol, muted, seq)
        applyStateToFrames(browser, normalizedVol, muted)
    }

    /**
     * 动态更新目标音量与静音状态，并实时分发至浏览器当前所有 Frame 及前置注入配置。
     *
     * @param browser 活跃的 CEF 浏览器实例（若为 null 则仅更新期望状态）
     * @param volume 目标音量（0.0 ~ 1.0）
     * @param muted 是否静音
     */
    fun updateState(browser: CefBrowser?, volume: Float, muted: Boolean) {
        val normalizedVol = volume.coerceIn(0f, 1f)
        val stateChanged: Boolean
        val needsRegistration: Boolean
        val seq: Long
        synchronized(lock) {
            if (detached) return
            stateChanged = (desiredVolume != normalizedVol || desiredMuted != muted)
            desiredVolume = normalizedVol
            desiredMuted = muted
            needsRegistration = (registeredScriptId == null)
            if (stateChanged || needsRegistration) {
                registrationSeq++
            }
            seq = registrationSeq
        }

        if (browser != null) {
            if (stateChanged || needsRegistration) {
                ensurePageDomainAndRegisterScript(browser, normalizedVol, muted, seq)
            }
            applyStateToFrames(browser, normalizedVol, muted)
        }
    }

    /**
     * 响应 CEF Frame 生命周期事件（如加载提交、刷新或重新绑定），
     * 幂等补充注册前置脚本并向该 Frame 立即下发当前最新音频状态。
     *
     * @param browser 宿主 CEF 浏览器实例
     * @param frame 触发生命周期的 Frame 实例
     */
    fun onFrameLifecycle(browser: CefBrowser, frame: CefFrame) {
        val vol: Float
        val muted: Boolean
        val needsRegistration: Boolean
        val seq: Long
        synchronized(lock) {
            if (detached) return
            vol = desiredVolume
            muted = desiredMuted
            needsRegistration = (registeredScriptId == null)
            if (needsRegistration) {
                registrationSeq++
            }
            seq = registrationSeq
        }

        if (needsRegistration) {
            ensurePageDomainAndRegisterScript(browser, vol, muted, seq)
        }
        val script = buildSyncScript(vol, muted)
        executeSyncScriptOnFrame(frame, script)
    }

    /**
     * 解绑当前音频控制器，标记状态已分离并清理注入凭证（不关闭共享的 CefDevToolsClient 实例）。
     */
    fun detach() {
        synchronized(lock) {
            detached = true
            registeredScriptId = null
        }
        AppLogger.d(TAG, "嵌入式浏览器音频控制器已解绑 (detach)")
    }

    private fun ensurePageDomainAndRegisterScript(
        browser: CefBrowser,
        volume: Float,
        muted: Boolean,
        seq: Long
    ) {
        val client: CefDevToolsClient? = try {
            browser.devToolsClient
        } catch (t: Throwable) {
            AppLogger.d(TAG, "获取 devToolsClient 失败: ${t.message}")
            null
        }

        if (client == null || client.isClosed) {
            return
        }

        val shouldEnablePage: Boolean
        synchronized(lock) {
            if (detached) return
            shouldEnablePage = !pageDomainEnabled
        }

        if (shouldEnablePage) {
            try {
                client.executeDevToolsMethod("Page.enable")
                    .whenComplete { _, error ->
                        if (error != null) {
                            AppLogger.d(TAG, "Page.enable 响应异常（已降级）: ${error.message}")
                        } else {
                            synchronized(lock) {
                                pageDomainEnabled = true
                            }
                        }
                    }
            } catch (t: Throwable) {
                AppLogger.d(TAG, "发送 Page.enable 失败: ${t.message}")
            }
        }

        try {
            val scriptSource = buildInstallationScript(volume, muted)
            val params = buildJsonObject {
                put("source", scriptSource)
            }.toString()

            client.executeDevToolsMethod("Page.addScriptToEvaluateOnNewDocument", params)
                .whenComplete { response, error ->
                    if (error != null) {
                        AppLogger.w(TAG, "注册前置音频拦截脚本失败: ${error.message}")
                        return@whenComplete
                    }
                    try {
                        val newId = parseScriptIdentifier(response)
                        var oldIdToRemove: String? = null
                        var discardNewId = false
                        synchronized(lock) {
                            if (detached || seq != registrationSeq) {
                                discardNewId = true
                            } else {
                                oldIdToRemove = registeredScriptId
                                registeredScriptId = newId
                            }
                        }
                        val oldId = oldIdToRemove
                        if (discardNewId) {
                            if (newId != null && !client.isClosed) {
                                removeScriptSafely(client, newId)
                            }
                        } else if (oldId != null && !client.isClosed) {
                            removeScriptSafely(client, oldId)
                        }
                    } catch (t: Throwable) {
                        AppLogger.d(TAG, "处理 Page.addScriptToEvaluateOnNewDocument 响应异常: ${t.message}")
                    }
                }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "调用 Page.addScriptToEvaluateOnNewDocument 异常: ${t.message}")
        }
    }

    private fun removeScriptSafely(client: CefDevToolsClient, scriptId: String) {
        try {
            if (client.isClosed) return
            val params = buildJsonObject {
                put("identifier", scriptId)
            }.toString()
            client.executeDevToolsMethod("Page.removeScriptToEvaluateOnNewDocument", params)
                .whenComplete { _, error ->
                    if (error != null) {
                        AppLogger.d(TAG, "移除旧前置脚本 $scriptId 异常（已忽略降级）: ${error.message}")
                    }
                }
        } catch (t: Throwable) {
            AppLogger.d(TAG, "调用 Page.removeScriptToEvaluateOnNewDocument 失败: ${t.message}")
        }
    }

    private fun parseScriptIdentifier(responseJson: String?): String? {
        if (responseJson.isNullOrBlank()) return null
        return try {
            val element = Json.parseToJsonElement(responseJson)
            element.jsonObject["identifier"]?.jsonPrimitive?.content
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyStateToFrames(browser: CefBrowser, volume: Float, muted: Boolean) {
        try {
            val frames = mutableListOf<CefFrame>()
            val mainFrame = browser.mainFrame
            if (mainFrame != null && mainFrame.isValid) {
                frames.add(mainFrame)
            }
            val identifiers = browser.frameIdentifiers
            if (identifiers != null) {
                for (id in identifiers) {
                    if (id != null) {
                        val frame = browser.getFrameByIdentifier(id)
                        if (frame != null && frame.isValid) {
                            frames.add(frame)
                        }
                    }
                }
            }

            val script = buildSyncScript(volume, muted)
            val seen = HashSet<String>()
            for (frame in frames) {
                val frameId = try {
                    frame.identifier
                } catch (_: Throwable) {
                    null
                } ?: continue

                if (seen.add(frameId)) {
                    executeSyncScriptOnFrame(frame, script)
                }
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "向浏览器 Frame 应用音频状态异常: ${t.message}")
        }
    }

    private fun executeSyncScriptOnFrame(frame: CefFrame, script: String) {
        try {
            if (frame.isValid) {
                val url = try {
                    frame.url
                } catch (_: Throwable) {
                    null
                }
                val resolvedUrl = if (!url.isNullOrBlank()) url else "uiforge://audio-sync"
                frame.executeJavaScript(script, resolvedUrl, 0)
            }
        } catch (t: Throwable) {
            AppLogger.d(TAG, "在 Frame 执行音频同步脚本失败: ${t.message}")
        }
    }

    private fun buildSyncScript(volume: Float, muted: Boolean): String {
        val volStr = String.format(Locale.US, "%.4f", volume)
        val mutedStr = muted.toString()
        val installScript = buildInstallationScript(volume, muted)
        return """
            try {
                if (window.__uiforgeAudio && typeof window.__uiforgeAudio.apply === 'function') {
                    window.__uiforgeAudio.apply($volStr, $mutedStr);
                } else {
                    $installScript
                }
            } catch (_) {}
        """.trimIndent()
    }

    private fun buildInstallationScript(volume: Float, muted: Boolean): String {
        val volStr = String.format(Locale.US, "%.4f", volume)
        val mutedStr = muted.toString()
        return INSTALL_SCRIPT_TEMPLATE
            .replace("__INIT_VOL__", volStr)
            .replace("__INIT_MUTED__", mutedStr)
    }
}
