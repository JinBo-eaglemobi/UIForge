import AppManager = gameLib.AppManager;
import Browser = Laya.Browser;
import Environment = tsCore.Environment;
import EnvType = tsCore.EnvType;
import HTTPUtils = tsCore.HTTPUtils;
import Player = gameLib.Player;
import Render = Laya.Render;
import SceneManager = gameLib.SceneManager;
import {HttpFilter} from "./HttpFilter";

/**
 * 全局异常捕获与错误日志上报模块
 */
export class ErrorReporter {

    /**
     * 注册 window.onerror 全局异常捕获与上报（需在 HTTPUtils.filter 初始化之后调用）
     */
    public static init(startTimer: number): void {
        window.onerror = (msg: Event | string, url: string, line: number, column: number, error?: Error) => {
            if (window["sendErrorVerifies"] && !window["sendErrorVerifies"](msg, url)) {
                return
            }
            if (error) {
                if (AppManager.isIOS && Environment.active !== EnvType.PROD) {
                    alert(`something went wrong !!!\n${msg}\n${error.stack}`)
                }
                const httpFilter = HTTPUtils.filter as HttpFilter
                const errorLog: any = {
                    version: 2.0,
                    time: Browser.now(),
                    codeVersion: Player.inst.codeVersion,
                    userMobile: Player.inst.mobile,
                    gameId: Player.inst.gameId,
                    playCount: Player.inst.playCount,
                    timeRatio: HTTPUtils.timeAccelerationRatio,
                    url: url,
                    line: line,
                    column: column,
                    isGuest: Player.inst.isGuest,
                    startupTimer: startTimer,
                    content: msg,
                    userAgent: Laya.Browser.userAgent,
                    tack: error.stack,
                    parseParam: (Render.isConchApp && Player.inst.parseParam != null) ? JSON.stringify(Player.inst.parseParam) : null,
                    netResult: (httpFilter?.netResult.length > 0 && Player.inst.gameId !== gameLib.CommonCmd.GAME_HOME) ? JSON.stringify(httpFilter.netResult) : [],
                    gameAttached: JSON.stringify(Player.inst.gameData?.attachedDebugData) || null
                }
                window["sendError"]?.(errorLog)
                SceneManager.inst.gameErrorExit()
            }
        }
    }
}
