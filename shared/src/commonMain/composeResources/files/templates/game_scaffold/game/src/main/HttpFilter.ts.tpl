import IHttpFilter = tsCore.IHttpFilter;
import HTTPUtils = tsCore.HTTPUtils;
import StateCode = gameLib.StateCode;
import Player = gameLib.Player;
import GuestModel = game.GuestModel;
import Urls = gameLib.Urls;
import AnalyticsManager = gameLib.AnalyticsManager;
import Environment = tsCore.Environment;
import EnvType = tsCore.EnvType;
import Browser = Laya.Browser;
import Log = tsCore.Log;
import App = tsCore.App;
import Action = game.Action;
import HttpCode = gameLib.HttpCode;

export class HttpFilter implements IHttpFilter {

    customResult: {
        [p: string]: ((url: string, value: any, complete?: ParamHandler, error?: ParamHandler, timeout?: ParamHandler) => boolean) | Laya.Handler
    } = {}
    netResult: any[] = []

    errorResult(error: any, ajaxRequest: tsCore.AjaxRequest) {
        let url = ajaxRequest.url
        const data = {
            url: ajaxRequest.url,
            data: ajaxRequest.data
        }
        Log.debug(`error http ${data} ${error}`)
        const host = url?.split("?")?.[0]
        const value = `status=${ajaxRequest.http.status}_` + host?.substringAfterLast(":")
        AnalyticsManager.ga("event", "game_wrong_interface" + (Environment.active == EnvType.DEV ? "_dev" : ""), "wrong_interface", value)
    }

    timeout(ajaxRequest: tsCore.AjaxRequest): void {
    }

    filterSendData(url: string, value: any) {
        if (value) {
            if (Browser.onLayaRuntime) {
                value.device = 1
            } else {
                value.device = 0
            }
        }
        value = HTTPUtils.parseJson(value)
        return value
    }

    filterResultData(url: string, value: HttpResponse, ajaxRequest: tsCore.AjaxRequest): any {
        if (Player.inst.isGuest && value && value.data) // 单机游戏 游戏永远开启状态
            value.data.game_status = 1

        if (url.indexOf("game/server-time") == -1)
            this.netResult.push({time: Browser.now(), url: url, data: value, stack: new Error().stack})

        if (this.netResult.length > 5)
            this.netResult.splice(0, this.netResult.length - 5)

        if ((value.code == HttpCode.LOGIN_INVALIDITY || value.code == HttpCode.GAME_PAUSE) && StateCode.execute(value.code, value)) {
            return value.code
        }

        if (Environment.active !== EnvType.PROD && value.code == HttpCode.OK) {
            App.inst.sendAction(Action.UPDATE_DEBUG_INFO, {odds: value.data.odds, point: value.data.point})
        }

        if (value.code != 200) {
            AnalyticsManager.ga("event", "wrong_code" + (Environment.active == EnvType.DEV ? "_dev" : ""), ajaxRequest.url, JSON.stringify(ajaxRequest.data))
        }

        return value
    }

    interceptSend(url: string, value: any, complete?: ParamHandler, error?: ParamHandler, timeout?: ParamHandler, ajaxRequest?: tsCore.AjaxRequest): boolean {
        if (value) {
            value.token = Player.inst.token
            value.roomId = Player.inst.gameId
        }
        if (Player.inst.isGuest && url.endsWith(Urls.URL_GAME_SCRATCHER_LOTTERY)) {
            runFun(complete, (<GuestModel>Player.inst.guestModel).openHandler(value))
            return true;
        }

        for (let key in this.customResult) {
            if (url.endsWith(key)) {
                let fuc = this.customResult[key]
                if (runFun(fuc, url, value, complete, error, timeout) == true) {
                    return true
                }
            }
        }

        return false
    }

    parseData(data: HttpResponse) {
        if (!data) return 0
        const serverTime = data.server_time ?? data.data?.server_time ?? 0
        return serverTime * 1000
    }

}
