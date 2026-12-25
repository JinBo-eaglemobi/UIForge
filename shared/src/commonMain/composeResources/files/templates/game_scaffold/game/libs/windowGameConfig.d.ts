/**
 * build/config.js 注入的引擎视口与屏幕适配配置契约
 */
interface WindowGameConfig {
    gameWidth: number
    gameHeight: number
    scaleMode?: string
    screenMode?: string
    alignV?: string
    alignH?: string
}

interface Window {
    gameConfig: WindowGameConfig
}
