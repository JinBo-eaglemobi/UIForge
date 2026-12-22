import HTTPUtils = tsCore.HTTPUtils;

/**
 * 服务器时间定时同步模块
 */
export class ServerTimeSync {

    private static serverTimeUrl: string
    private static lastCheckServerTime = 0

    /** 开启服务器时间检查 */
    public static start(url: string): void {
        ServerTimeSync.serverTimeUrl = url
        ServerTimeSync.syncHandler()
        ServerTimeSync.stop()
        Laya.timer.loop(HTTPUtils.checkServerTimeDelta, ServerTimeSync, ServerTimeSync.syncHandler)
    }

    /** 关闭服务器时间检查 */
    public static stop(): void {
        Laya.timer.clear(ServerTimeSync, ServerTimeSync.syncHandler)
    }

    private static syncHandler(): void {
        const checkTime = HTTPUtils.getTimer()
        if (checkTime < ServerTimeSync.lastCheckServerTime || checkTime - ServerTimeSync.lastCheckServerTime >= HTTPUtils.checkServerTimeDelta) {
            HTTPUtils.create().onComplete((data) => {
                if (data.code == gameLib.HttpCode.OK) {
                    HTTPUtils.syncServerTime(data.data)
                }
            }).setUrl(ServerTimeSync.serverTimeUrl).call()
            ServerTimeSync.lastCheckServerTime = checkTime
        }
    }
}
