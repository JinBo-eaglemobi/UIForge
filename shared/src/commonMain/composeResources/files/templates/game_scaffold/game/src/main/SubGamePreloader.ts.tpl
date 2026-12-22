import AppRecordManager = gameLib.AppRecordManager;
import AssetsLoader = gameLib.AssetsLoader;
import ConfigKit = tsCore.ConfigKit;
import GameConfigKit = gameLib.GameConfigKit;
import Player = gameLib.Player;
import Render = Laya.Render;
import UtilKit = tsCore.UtilKit;

/**
 * 子游戏直跳前置资源与依赖库加载器
 */
export class SubGamePreloader {

    /**
     * 加载直跳子游戏的 res 配置与依赖脚本（需在 LandscapeAdapter.initFlag() 之后、Laya 引擎初始化之前执行）
     * @returns true=无需预加载或加载成功；false=未能获取到有效 res 配置，需中断启动
     */
    public static async load(): Promise<boolean> {
        const execute = AppRecordManager.executeJson
        if (!execute) return true

        let gameName = execute.gameName
        if (execute.openGame) {
            gameName = GameConfigKit.gameNameCanonical(execute.openGame)
        }
        let resDir = gameName.firstLowerCase()
        if (Player.inst.data.isNewLandscapeGame) {
            resDir = `${resDir}-H`
        }

        let res = GameConfigKit.gameRes(gameName, true)
        if (!res) {
            res = await new Promise<ResConfig>((resolve) => {
                let gameResJS = `${ConfigKit.get("baseUrls")[0]}${resDir}/res${AssetsLoader.inst.httpProtocol ? "" : ".min"}.js`
                gameResJS = gameResJS + "?v=" + window["version"](gameResJS)
                window["loadContent"](gameResJS, (content: string) => {
                    if (content) {
                        UtilKit.loadScript(content, true, Render.isConchApp ? null : "res.js")
                        resolve(GameConfigKit.gameRes(gameName, true))
                    } else {
                        resolve(null)
                    }
                }, [], () => {
                    resolve(null)
                })
            })
        }
        if (!res) return false

        if (res.libs?.length > 0) {
            await new Promise<void>((resolve) => {
                let i = res.libs.length
                // @ts-ignore
                window.loadScript(res.libs, false, () => {
                    i--
                    if (i == 0) resolve()
                })
            })
        }
        return true
    }
}
