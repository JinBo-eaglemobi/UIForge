import { GameData } from "../GameData"

/**
 * {{PROJECT_NAME}} 主游戏场景（对齐 @Component({autoInit: false}) 装饰器与纯 UIFactory 数据驱动加载）
 */
@Component({autoInit: false})
export class {{GAME_PASCAL}}Scene extends gameLib.BaseScene<GameData> {

    protected override onInit() {
        super.onInit()

    }

}
