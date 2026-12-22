import BaseSlotGameData = gameLib.BaseSlotGameData

/**
 * {{PROJECT_NAME}} 游戏业务数据模型（ 游戏内 GameData，支持 @Component 自动注册）
 */
@Component
export class GameData extends BaseSlotGameData {

    bets: any[]

    constructor() {
        super()
        this.betMoney = [1, 2, 5, 10, 20, 50]
        this.betValue = this.betMoney[0]
    }

    /**
     * 实现基类抽象方法：初始化 Slots 数据
     */
    override initData(): void {
    }

    /**
     * 获取总下注金额
     */
    override getTotalBetMoney(): number {
        return this.betValue || 0
    }

}
