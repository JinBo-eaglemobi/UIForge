import Proxys = tsCore.Proxys;
import Handler = Laya.Handler;
import Render = Laya.Render;
import Player = gameLib.Player;
import AppManager = gameLib.AppManager;
import AppRecordManager = gameLib.AppRecordManager;
import ActionLib = gameLib.ActionLib;
import AssetsLoader = gameLib.AssetsLoader;
import ELoader = tsCore.ELoader;
import StringUtil = tsCore.StringUtil;
import Loader = Laya.Loader;
import LanguageUtils = tsCore.LanguageUtils;
import IFormatPath = tsCore.IFormatPath;
import UtilKit = tsCore.UtilKit;
import Log = tsCore.Log;
import Browser = Laya.Browser;
import Path = tsCore.Path;

export class MainProxy extends Proxys implements IFormatPath {

    constructor() {
        super();

        AssetsLoader.inst.customLoader = this.onLoaderConfig.bind(this)
        AssetsLoader.inst.customLoaderRes = this.onLoaderRes.bind(this)

        Path.formatPath.push(this)

        const audio = document.createElement("audio")
        const supportOgg = audio.canPlayType('audio/ogg')
        const supportAcc = audio.canPlayType('audio/acc')
        audio.remove()
        Log.debug(`audio support ogg=${supportOgg} acc=${supportAcc}`)

        AssetsLoader.soundFilter = {
            filter(url: string, res: LoadRes) {
                if (Browser.onMac || Browser.onIOS || Browser.onIPhone || Browser.onIPad) {
                    if (supportOgg) {
                    } else if (supportAcc) {
                        res.url = url.replace(/\.ogg$/, ".aac")
                    } else return false
                }
                return true
            }
        }
    }

    initEvent() {
        this.regAction(ActionLib.INIT_DEVICE_DATA, this, this.initDeviceDataHandler)
        this.regAction(ActionLib.CHECK_LOGIN_STATE, this, this.checkLoginStateHandler)
        this.regAction(ActionLib.GAME_INSERT_EXTENSION, this, this.onInsertExtension, null, 0)
    }

    /** 纯数据驱动 UIFactory 扩展预留钩子（已剥离官方 .fui 二进制包 bindView 注册） */
    private onInsertExtension() {
    }

    path(url: string): string {
        if (Browser.onMac || Browser.onIOS || Browser.onIPhone || Browser.onIPad) {
            url = url.replace(/\.ogg$/, ".aac")
        }
        return url
    }

    private onLoaderRes(res: LoadRes[]) {
    }

    private onLoaderConfig(complete: ParamHandler, errorHandler: ParamHandler) {
        Log.debug("load config start")

        let language = Player.inst.urlParam.language === "en" ? "" : Player.inst.urlParam.language
        let languageLibStrUrl = "languages/lib_str.xml";
        let gameDataUrl = "configs/dataConfig_" + Player.inst.data.getCountry(Player.inst.urlParam) + (AssetsLoader.inst.httpProtocol ? "" : ".min") + ".js";

        let loadInitData = [
            {url: gameDataUrl, type: Loader.TEXT},
            {url: languageLibStrUrl, type: Loader.XML}
        ];

        ELoader.loader.load(loadInitData, Handler.create(this, loadXMLComplete));

        function loadXMLComplete(success: boolean) {
            if (!success) {
                Log.warn("部分初始化配置或语言包加载未命中，使用自研本地兜底配置继续启动")
            }
            let gameDataJS = ELoader.loader.getRes(gameDataUrl)
            let languageLibStrXml = ELoader.loader.getRes(languageLibStrUrl)

            if (gameDataJS) {
                UtilKit.loadScript(gameDataJS + (Render.isConchApp ? "" : '\n//@ sourceURL=' + "gameData.js"))
            }
            if (languageLibStrXml) {
                LanguageUtils.inst.setXml(languageLibStrXml)
            }

            ELoader.loader.clearRes(gameDataUrl)

            LanguageUtils.inst.replaces["unit"] = Player.inst.getCurrencyUnit()
            Log.debug("load config complete")
            runFun(complete)
        }
    }

    /** 检查登录状态 */
    private checkLoginStateHandler(handler: ParamHandler) {
        if (Player.inst.urlParam.isJumpPage()) {
            if (Player.inst.isGuest || AppRecordManager.executeJson != null) {
                runFun(handler, 200)
                return
            } else if (Player.inst.token == null) {
                runFun(handler, -1)
                return
            }
        }
        if (Player.inst.token) {
            Player.inst.login.loginToken((data: any) => {
                if (data?.code == 200) {
                    runFun(handler, 200)
                } else {
                    Player.inst.token = null
                    this.checkLoginStateHandler(handler)
                }
            })
            return
        }
        runFun(handler, 200)
    }

    private initDeviceDataHandler() {
        this.removeAllAction(ActionLib.INIT_DEVICE_DATA);
        if (Render.isConchApp) {
            AppManager.getIMEI(this.imeiHandler.bind(this))
        } else {
            this.imeiHandler("");
        }
    }

    private imeiHandler(str: string) {
        AppManager.log("imei = " + str);
        if (Render.isConchApp && Player.inst.currentAppVersion > 53) {
            AppManager.getMetaData("MTA_CHANNEL", this.channelHandler.bind(this))
        } else {
            this.sendAction(ActionLib.START_MAIN_LOAD_RES);
        }
    }

    private channelHandler(str: string) {
        let obj = JSON.parse(str);
        Player.inst.channelName = obj.data;
        this.sendAction(ActionLib.START_MAIN_LOAD_RES);
    }

}
