import BaseStarter = gameLib.BaseStarter
import Player = gameLib.Player
import { GameData } from "./GameData"
import { {{GAME_PASCAL}}Model } from "./{{GAME_PASCAL}}Model"
import { {{GAME_PASCAL}}Servlet } from "./{{GAME_PASCAL}}Servlet"
import { {{GAME_PASCAL}}Scene } from "./view/{{GAME_PASCAL}}Scene"

/**
 * {{PROJECT_NAME}} 游戏启动入口类（对齐 @AppMain 装饰器体系）
 */
@AppMain
export class {{GAME_PASCAL}}Starter extends BaseStarter implements IRunApplication {

    @Resource
    private gameData: GameData
    @Resource("{{GAME_PASCAL}}Model")
    override gameModel: {{GAME_PASCAL}}Model
    @Resource("{{GAME_PASCAL}}Servlet")
    override gameServlet: {{GAME_PASCAL}}Servlet

    /**
     * 框架自动实例化 @Component 与 @Resource 后触发启动生命周期，在此集中完成全局初始化配置
     */
    start(): void {
        const exported = window["__uiforgeExported"] || {}
        const rawBase: string = exported.assetDir || {{RES_BASE_PATH}}
        // Laya.loader 会自动拼接 Laya.URL.basePath ("assets/")，需去掉前导 assets/ 以命中预加载缓存并防止 assets/assets/ 404
        tsCore.UIFactory.resBasePath = rawBase.replace(/^\/?assets\//, "")

        Player.inst.gameData = this.gameData
        if (Player.inst.isGuest) {
            Player.inst.addCoupons(Player.inst.getGuestCoupons())
        }

        if (this.gameModel) {
            this.gameModel.gameCode = Player.inst.gameId
        }
        if (this.gameServlet) {
            this.gameServlet.networkName = "{{GAME_DIR}}"
        }
    }

    protected override onCreateScene(handler: ParamHandler) {
        super.onCreateScene(handler)
        // 纯代码 UIFactory 模式不依赖 .fui 二进制包，直接实例化 Scene 并挂载到 GRoot
        Laya.timer.callLater(this, async () => {
            const exported = window["__uiforgeExported"] || {}
            const layoutDir: string = exported.layoutDir || ""
            const rawMainBundleUrl: string = exported.mainBundleUrl || `${layoutDir}/Main.json`
            const rawMainLayoutKey: string = exported.mainLayoutKey || rawMainBundleUrl

            const mainBundleUrl = rawMainBundleUrl.removeAll("assets/")
            const mainLayoutKey = rawMainLayoutKey.removeAll("assets/")
            const folderBundles = exported.folderBundles || {}
            const bundleUrls: string[] = []
            for (const key in folderBundles) {
                const url = String(folderBundles[key] || "").removeAll("assets/")
                if (url && bundleUrls.indexOf(url) < 0) {
                    bundleUrls.push(url)
                }
            }
            if (mainBundleUrl && bundleUrls.indexOf(mainBundleUrl) < 0) {
                bundleUrls.unshift(mainBundleUrl)
            }
            for (const url of bundleUrls) {
                await tsCore.UIFactory.loadBundle(url)
            }

            const scene = tsCore.UIFactory.createFromConfig(mainLayoutKey,
                undefined, 0, 0, {{GAME_PASCAL}}Scene)
            this.baseScene = scene
            fgui.GRoot.inst.addChild(scene)
            runFun(handler)
        })
    }

}
