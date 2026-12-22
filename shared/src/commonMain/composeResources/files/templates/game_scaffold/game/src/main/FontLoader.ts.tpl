import Log = tsCore.Log;
import Browser = Laya.Browser;

/**
 * Outfit 字体加载器
 * 按优先级 woff2 -> woff -> ttf 逐个尝试加载，首个成功格式即采用
 */
export class FontLoader {

    /** 字体族名称（与 CSS @font-face 的 font-family 保持一致） */
    public static readonly FONT_FAMILY = "Outfit";

    /** 字体资源相对路径（对齐 GameMania：assets/font/） */
    private static readonly FONT_DIR = "assets/font/";

    /** 候选格式列表（按优先级降序排列） */
    private static readonly CANDIDATES: ReadonlyArray<{ ext: string; format: string }> = [
        {ext: "woff2", format: "woff2"},
        {ext: "woff", format: "woff"},
        {ext: "ttf", format: "truetype"}
    ];

    /**
     * 加载 Outfit 字体（按优先级降级）
     * @returns true=加载并注册成功；false=环境不支持或全部格式失败
     */
    public static async load(): Promise<boolean> {
        if (Browser.onLayaRuntime || !("fonts" in document)) {
            Log.debug("[FontLoader] 当前环境不支持 document.fonts，跳过 JS 字体加载");
            return false;
        }

        for (const candidate of FontLoader.CANDIDATES) {
            const url = FontLoader.FONT_DIR + "outfit." + candidate.ext;
            try {
                const fontFace = new FontFace(
                    FontLoader.FONT_FAMILY,
                    `url('${url}') format('${candidate.format}')`,
                    {display: "swap"}
                );
                await fontFace.load();
                (document.fonts as any).add(fontFace);
                Log.debug(`[FontLoader] 字体加载成功: ${candidate.format} -> ${url}`);
                return true;
            } catch (e) {
                Log.warn(`[FontLoader] ${candidate.format} 加载失败，尝试降级下一格式: ${url}`, e);
            }
        }
        Log.error("[FontLoader] Outfit 字体所有格式均加载失败，将使用系统默认字体");
        return false;
    }
}
