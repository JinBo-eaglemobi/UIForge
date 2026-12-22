import AppManager = gameLib.AppManager;
import AppRecordManager = gameLib.AppRecordManager;
import Environment = tsCore.Environment;
import EnvType = tsCore.EnvType;
import Log = tsCore.Log;

/**
 * iOS 平台初始化逻辑模块
 */
export class IOSAdapter {

    /**
     * 初始化 iOS viewport meta 标签（在引擎初始化前执行）
     */
    public static setupViewport(): void {
        if (Environment.active != EnvType.PROD && AppManager.isIOS) {
            Log.debug("Enable IOS")
        }
        if (AppManager.isIOS) {
            const metas = document.getElementsByTagName('meta')
            let i = 0, flag = false, meta: HTMLMetaElement
            const content = 'width=device-width,initial-scale=1.0,minimum-scale=1.0,maximum-scale=1.0,user-scalable=no,viewport-fit=cover'
            while (i < metas.length) {
                meta = metas[i]
                if (meta.name == 'viewport') {
                    meta.content = content
                    flag = true
                    break
                }
                i++
            }
            if (!flag) {
                meta = document.createElement('meta')
                meta.name = 'viewport'
                meta.content = content
                document.getElementsByTagName('head')[0].appendChild(meta)
            }
        } else {
            Log.debug("not an official ios app")
        }
    }

    /**
     * 初始化 iOS 专属退出钩子与滑动返回手势（在 Laya 引擎初始化完成后执行）
     */
    public static init(): void {
        if (!AppManager.isIOS) return

        const closeGame = gameLib.SceneManager.inst.closeGame
        gameLib.SceneManager.prototype.closeGame = () => {
            closeGame.call(gameLib.SceneManager.inst)
            window["backGame"]?.()
        }

        let startTouches: TouchList
        let startTime = 0
        const minDistance = 50
        const minSpeed = 0.5

        Laya.Render.canvas.addEventListener("touchstart", (event: TouchEvent) => {
            if (event.touches?.length === 1) {
                startTouches = event.touches
                startTime = Date.now()
            }
        })

        Laya.Render.canvas.addEventListener("touchend", (event: TouchEvent) => {
            if (event.changedTouches?.length === 1) {
                const endTouches = event.changedTouches
                const endTime = Date.now()

                const distanceX = endTouches[0].clientX - startTouches[0].clientX
                const distanceY = endTouches[0].clientY - startTouches[0].clientY
                const distance = Math.sqrt(distanceX * distanceX + distanceY * distanceY)
                const duration = endTime - startTime
                const speed = distance / duration

                if (distance > minDistance && speed > minSpeed && Math.abs(distanceX) > Math.abs(distanceY)) {
                    Log.debug('swiping triggers the back action')
                    AppRecordManager.backHistory(true)
                }
            }
        })
    }
}
