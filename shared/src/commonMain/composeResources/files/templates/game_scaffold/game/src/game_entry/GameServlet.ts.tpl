import GameServlet = gameLib.GameServlet
import { GameData } from "./GameData"

/**
 * {{PROJECT_NAME}} 网络通信与游戏状态校验服务（对齐 @Component 自动注册）
 */
@Component
export class {{GAME_PASCAL}}Servlet extends GameServlet<GameData> {

    constructor() {
        super()
        this.networkName = "{{GAME_DIR}}"
    }

    /**
     * 解析服务端初始化返回的房间/用户数据
     */
    protected override parseInitData(data: any): void {
    }

}
