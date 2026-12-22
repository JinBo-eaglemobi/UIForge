import ConfigKit = tsCore.ConfigKit;
import Player = gameLib.Player;
import SpineUtils = tsCore.SpineUtils;

/**
 * PC 横屏新版游戏 (-H) 判定与资源钩子适配器（纯 UIFactory 模式，已剥离二进制 UI 包拦截）
 */
export class LandscapeAdapter {

    /**
     * 初始化是否为 PC 横屏新版游戏标志（需在 SubGamePreloader.load() 之前执行）
     */
    public static initFlag(): void {
        const onPC = window.navigator.userAgent.indexOf("Mobile") == -1
        const newLandscapeGames: number[] = ConfigKit.get("newLandscapeGames") || []
        const isNewLandscape = newLandscapeGames.indexOf(Player.inst.gameId) !== -1
        Player.inst.data.isNewLandscapeGame = onPC && isNewLandscape
    }

    /**
     * 挂载 -H 骨骼与组件适配钩子（需在 AssetsLoader.inst.loadMain() 之前执行）
     */
    public static applyHooks(): void {
        if (!Player.inst.data.isNewLandscapeGame) return

        const createSpine = SpineUtils.createSpine
        SpineUtils.createSpine = (url: string | ISkeletonData, optional?: ISkeletonData, skeletonClass?) => {
            let _url: string
            let skeletonData: ISkeletonData
            if (typeof url !== "string") {
                skeletonData = url
                _url = skeletonData.url
            } else {
                _url = url
            }

            if (_url && !_url.contains("-H")) {
                const simpleName = Player.inst.simpleName
                _url = _url.replaceAll(simpleName, simpleName + "-H")
            }

            if (skeletonData) skeletonData.url = _url
            else url = _url

            return createSpine.call(SpineUtils, url, optional, skeletonClass)
        }

        const playSpine = SpineUtils.playSpine
        SpineUtils.playSpine = (skeleton: tsCore.GSkeleton | tsCore.GSpineSkeleton, url: string, nameOrIndex?: string | number | (string | number)[] | ISkeletonPlay, loop?: boolean, playComplete?: ParamHandler, loaderComplete?: ParamHandler, aniMode?: number) => {
            if (url && !url.contains("-H")) {
                const simpleName = Player.inst.simpleName
                url = url.replaceAll(simpleName, simpleName + "-H")
            }
            return playSpine.call(SpineUtils, skeleton, url, nameOrIndex, loop, playComplete, loaderComplete, aniMode)
        }

        Object.defineProperty(game.ActivityButton.prototype, "setCorner", {
            value: function (value: number) {
                this.tempValue = value
                this.contentText.text = "" + value
                if (this.isAutoHide) this.visible = value > 0
            }
        })
    }
}
