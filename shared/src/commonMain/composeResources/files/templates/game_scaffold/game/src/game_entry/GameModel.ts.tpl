import SlotScrollModel = gameLib.SlotScrollModel
import { GameData } from "./GameData"

/**
 * {{PROJECT_NAME}} 游戏核心逻辑与滚动模型（对齐 @Component 自动注册）
 */
@Component
export class {{GAME_PASCAL}}Model extends SlotScrollModel<GameData> {

    constructor() {
        super()
        this.gameScreenType = Laya.Stage.SCREEN_HORIZONTAL
    }

    /**
     * 初始化模型数据与背景音乐配置
     */
    public override initModel(): void {
        super.initModel()
    }

}
