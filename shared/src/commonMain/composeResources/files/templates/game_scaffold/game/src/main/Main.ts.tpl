import StringUtil = tsCore.StringUtil;
import App = tsCore.App;
import Render = Laya.Render;
import HTTPUtils = tsCore.HTTPUtils;
import Handler = Laya.Handler;
import SceneManager = gameLib.SceneManager;
import Player = gameLib.Player;
import AssetsLoader = gameLib.AssetsLoader;
import ELoader = tsCore.ELoader;
import AppManager = gameLib.AppManager;
import GoldEffect = gameLib.GoldEffect;
import PromptWindow = gameLib.PromptWindow;
import JackpotBtn = game.JackpotBtn;
import JackpotWinWindow = game.JackpotWinWindow;
import LoadingWindow = gameLib.LoadingWindow;
import HomePrompt = gameLib.HomePrompt;
import JSUtils = gameLib.JSUtils;
import ImageWindow = gameLib.ImageWindow;
import Stat = Laya.Stat;
import EProxy = tsCore.EProxy;
import ActionLib = gameLib.ActionLib;
import Log = tsCore.Log;
import UtilKit = tsCore.UtilKit;
import ConfigKit = tsCore.ConfigKit;
import Browser = Laya.Browser;
import GRoot = fgui.GRoot;
import GameConfigKit = gameLib.GameConfigKit;
import AlertPanel = game.AlertPanel;
import AnalyticsManager = gameLib.AnalyticsManager;
import AutoSpinSetupWindow = game.AutoSpinSetupWindow;
import {HttpFilter} from "./HttpFilter"
import {LoginServlet} from "./LoginServlet"
import {MainProxy} from "./MainProxy"
import {FontLoader} from "./FontLoader"
import {IOSAdapter} from "./IOSAdapter"
import {LandscapeAdapter} from "./LandscapeAdapter"
import {SubGamePreloader} from "./SubGamePreloader"
import {ErrorReporter} from "./ErrorReporter"
import {ServerTimeSync} from "./ServerTimeSync"

/**
 * 游戏入口主类（采用纯 UIFactory 数据驱动加载）
 */
export class Main extends EProxy {

    static main: Main
    /** 游戏第一次启动时间 */
    startTimer: number
    private mainProxy: MainProxy

    constructor() {
        super()
        Main.main = this

        game.GameConfig.init()
        JSUtils.autoEscapeURL = false
        SceneManager.inst.gameWidth = window.gameConfig.gameWidth
        SceneManager.inst.gameHeight = window.gameConfig.gameHeight

        game.DefineConfig.init()
        // @ts-ignore
        gameLib.ActivityButton = game.ActivityButton

        fgui.UIConfig.defaultFont = Laya.Text.defaultFont = "Arial"
        fgui.UIConfig.modalLayerColor = "rgba(33,33,33,0.7)"

        Laya.ColorFilter["GRAY_MATRIX"] = [0.78, -0.05, 0.06, 0, 12.85, 0.01, 0.81, -0.02, 0, 12.85, -0.05, 0.05, 0.8, 0, 12.85, 0, 0, 0, 1, 0]

        ELoader.checkBaseUrl = this.customFun
        Player.inst.codeVersion = Laya.Utils.parseInt(ConfigKit.get("codeVersion"))
        Player.inst.urlParam = new gameLib.UrlParam({language: "", country: "ke"})
        Player.inst.uuid = UtilKit.randomChar()
        Player.inst.data = new game.GameData()
        this.mainProxy = new MainProxy()

        const resize = Player.inst.urlParam.getValue(null, "resize") || "1"
        Log.debug("resize", resize)
        App.run({

            onRun: async () => {
                if (await FontLoader.load()) {
                    fgui.UIConfig.defaultFont = Laya.Text.defaultFont = "Outfit"
                }
                LandscapeAdapter.initFlag()
                if (!(await SubGamePreloader.load())) {
                    return true
                }

                IOSAdapter.setupViewport()

                // @ts-ignore
                if (window.Laya3D) {
                    await new Promise<void>((resolve) => {
                        const config = new Config3D()
                        config.isAlpha = true
                        Laya3D.init(SceneManager.inst.gameWidth, SceneManager.inst.gameHeight,
                            config, Laya.Handler.create(this, () => {
                                resolve()
                            }))
                    })

                    Laya.Loader.parserMap[Laya3D.HIERARCHY] = Main._loadHierarchy
                } else {
                    Laya.init(SceneManager.inst.gameWidth, SceneManager.inst.gameHeight)
                }
            },
            onEngine: async () => {
                GRoot.inst.displayObject.name = "fguiRoot"

                AlertPanel.inst.displayObject.name = "alertPanel"
                Laya.stage.addChild(AlertPanel.inst.displayObject)
            },
            onEnd() {
                Main.main.init()
            },
            onFail() {
                Log.debug("init fail")
                window["onError"]()
            }
        }, {
            resize: !resize.equalsAny("false", "0"),
            init: {
                laya: false
            },
            isNotchEnable: AppManager.isIOS
        })
    }

    private init() {
        if (!Browser.onPC && !Browser.onIPad) App.enableHistory = true

        // 优先注册已缓存的自研 UIFactory 布局包（init & common），彻底替代 GM 二进制 .fui 包
        this.registerCustomInitLayouts()

        LandscapeAdapter.applyHooks()
        this.consumePreloadCache()

        AppManager.closeAppBack()
        IOSAdapter.init()

        ConfigKit.useWebp()
        this.startTimer = Laya.Browser.now()

        Player.inst.guestModel = new game.GuestModel()
        Player.inst.login = new LoginServlet()
        ELoader.loader.baseUrls = ConfigKit.get("baseUrls")

        if (Browser.onLayaRuntime && ELoader.loader.baseUrls?.length) {
            ELoader.loader.baseUrls.sort((a, b) => {
                const aa = a.contains("gamemania.co.ke")
                const bb = b.contains("gamemania.co.ke")
                if (aa && !bb) return 1
                if (!aa && bb) return -1
                return 0
            })
        }

        HTTPUtils.filter = new HttpFilter()
        HTTPUtils.defaultResponseType = "json"
        ErrorReporter.init(this.startTimer)

        Player.inst.urlParam.debug && Stat.show()
        App.updateDefaultScreen()

        App.initClass(GoldEffect, game.CouponWindow, game.RoomSlots, game.JackpotWindow,
            JackpotBtn, JackpotWinWindow, PromptWindow, game.CompleteBetWindow, game.BonusRuleWindow)

        const rechargeSdk = (game as any).RechargeSDK?.inst
        if (Player.inst.data.isNewLandscapeGame) {
            App.initClass(AutoSpinSetupWindow, game.AccountTransferWindow)
        } else if (Browser.onPC || Browser.onIPad) {
            App.inst.regAction(ActionLib.GAME_SHOW_ACCOUNT_TOP_UP, this, () => {
                if (rechargeSdk?.openDeposit) {
                    rechargeSdk.openDeposit().then((ok: boolean) => {
                        if (!ok) Browser.window.parent?.GameToHall?.openDepositAndWithdrawal?.(1)
                    })
                } else {
                    Browser.window.parent?.GameToHall?.openDepositAndWithdrawal?.(1)
                }
            })
        } else {
            App.initClass(game.AccountTransferWindow)
        }

        rechargeSdk?.load?.()

        this.mainProxy.initEvent()

        // 加载初始化ui
        AssetsLoader.inst.loadMain(this.initUIHandler.bind(this))
        App.inst.regAction(gameLib.ActionLib.GAME_UPDATE_DEFAULT_SCREEN, this, () => {
            App.updateDefaultScreen()
        })
        App.inst.regAction(ActionLib.GAME_REG_GAME_COMMON_CLASS, this, this.onRegGameCommonClass)
    }

    /** 清理 HTML 预注入脚本节点并消费预缓存资源与版本号 */
    private consumePreloadCache() {
        document.getElementById("id_gameRes")?.remove()
        document.getElementById("id_gameRes_min")?.remove()
        document.getElementById("id_gameConfig")?.remove()
        document.getElementById("id_gameConfig_min")?.remove()

        const parameter = window["$_parameter"]
        if (parameter) {
            let values = parameter["gameRes"] || parameter["gameRes_min"]
            if (values) {
                Laya.Loader.cacheRes(values[0], values[1])
            }
            values = parameter["gameConfig"] || parameter["gameConfig_min"]
            if (values) {
                Laya.Loader.cacheRes(values[0], values[1])
            }
        }
        if (window["$_version"]) Laya.URL.version = {...Laya.URL.version, ...window["$_version"]}
    }

    private initUIHandler() {
        if (!AppManager.isIOS) LoadingWindow.show(Player.inst.urlParam.isJumpPage() ? 1 : 0)

        App.inst.regAction(gameLib.ActionLib.START_MAIN_LOAD_RES, this, this.loadMainHandler)
        this.sendAction(gameLib.ActionLib.INIT_DEVICE_DATA)
    }

    private loadMainHandler() {
        App.inst.removeAllAction(ActionLib.START_MAIN_LOAD_RES)
        this.sendAction(ActionLib.CHECK_LOGIN_STATE, Handler.create(this, this.checkLoginResultHandler))
    }

    private checkLoginResultHandler(state: number) {
        if (state == -1) {
            JSUtils.login()
        } else {
            const serverStateUrl = ConfigKit.get("serverState") as string
            const commonRes = Browser.window["common"]
            const hasCommon = Array.isArray(commonRes) && commonRes.length > 0
            if (hasCommon) {
                AssetsLoader.inst.loadCommon(Handler.create(this, this.loadMainComplete, [serverStateUrl]))
            } else if (serverStateUrl) {
                ELoader.loader.load(
                    [{ url: serverStateUrl, type: Laya.Loader.TEXT }],
                    Handler.create(this, () => this.loadMainComplete(serverStateUrl))
                )
            } else {
                this.loadMainComplete(serverStateUrl)
            }
        }
    }

    /** 注册自研 UIFactory 初始化与公共组件布局包（依据 config.js 动态导出情况按需加载，严禁盲目请求导致 404） */
    private registerCustomInitLayouts() {
        try {
            const exported = window["__uiforgeExported"] || {};
            const folderBundles = exported.folderBundles || {};
            const layoutDir = exported.layoutDir || "res/layout";
            const initArr: Array<{ url: string; type?: string }> = ConfigKit.get("init") || [];

            for (const item of initArr) {
                const resData = ELoader.loader.getRes(item.url) || Laya.loader.getRes(item.url);
                if (resData) {
                    tsCore.UIFactory.registerBundle(resData);
                }
            }

            for (const pkgName of ["init", "init_layout", "common"]) {
                const relPath = folderBundles[pkgName];
                if (relPath && !initArr.some(i => i.url === relPath || i.url === `${layoutDir}/${pkgName}.json`)) {
                    const cached = ELoader.loader.getRes(relPath) || Laya.loader.getRes(relPath);
                    if (cached) {
                        tsCore.UIFactory.registerBundle(cached);
                    }
                }
            }
        } catch (err) {
            Log.warn("[Main] 自研初始化布局包按需注册跳过:", err)
        }
    }

    /** 主界面资源加载完成，通过 BaseStarter 进入开始游戏 */
    private loadMainComplete(serverUrl: string) {
        // 确保预加载完成的 init / common 布局包已注册至 tsCore.UIFactory
        this.registerCustomInitLayouts()

        let str = ELoader.loader.getRes(serverUrl)
        if (str != null) {
            let json = JSON.parse(str)
            if (json.state != 0) {
                if (json.device == 0 || (json.device == 1 && !Render.isConchApp) || (json.device == 2 && Render.isConchApp)) {
                    showRestrict(json)
                    return
                }
            }
        }

        function showRestrict(json: any) {
            let icon: string = json.icon
            if (StringUtil.isURL(icon)) {
                ImageWindow.inst.showTip(icon)
                return
            }
            HomePrompt.instance.showTip(0, json.message, function () {
                if (Render.isConchApp) {
                    AppManager.exit()
                }
            })
        }

        const singleGameUrl = ConfigKit.get("singleGameUrl")
        if (singleGameUrl && game.Urls?.GAME_SERVER_TIME) {
            ServerTimeSync.start(singleGameUrl + game.Urls.GAME_SERVER_TIME)
        }

        // 进入游戏主场景（若已指定默认 gameId 则直接拉起对应游戏模块，触发 @AppMain Starter；否则进入大厅）
        if (Player.inst.gameId > 0 && Player.inst.gameId !== gameLib.CommonCmd.GAME_HOME) {
            SceneManager.inst.openGame(null, Player.inst.gameId)
        } else {
            SceneManager.inst.showHomeScene()
        }

        if (Player.inst.gameName || Player.inst.gameId) {
            const gameName = Player.inst.gameName ?? GameConfigKit.gameName(Player.inst.gameId)
            let action = gameName?.replace(/\s+/g, "_") || "Home"
            if (Browser.window.APP || Render.isConchApp) {
                action += "_Page_View_App"
            } else if (Browser.onPC) {
                action += "_Page_View_PC"
            } else {
                action += "_Page_View_H5"
            }
            AnalyticsManager.send(action, "")
        }
    }

    /** 公共 UI 组件扩展注册钩子（纯 UIFactory 数据驱动模式，不再绑定官方 //gameCommon/ 二进制 .fui 包） */
    private onRegGameCommonClass() {
        this.registerCustomInitLayouts()
    }

    private customFun(url?: string) {
        let baseUrls: string[] = ConfigKit.get("baseUrls")
        return Laya.Browser.onLayaRuntime ? [baseUrls[0]] : [...baseUrls]
    }

    static _loadHierarchy(loader: Laya.Loader) {
        loader["_originType"] = loader.type;
        if (loader.cache) {
            loader["_createCache"] = true
            loader["_cache"] = false
        }
        loader.on(Laya.Event.LOADED, null, Laya3D["_onHierarchylhLoaded"], [loader]);
        loader.load(loader.url, Laya.Loader.JSON)
    }

}

new Main()
