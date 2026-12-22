baseUrls = ["./assets/"];

serverState = "configs/serverState.json";

openAnalytics = false;
// 代码版本号
codeVersion = 1;

// 由 UIForge 导出器动态编译写入实际导出情况，运行时按需加载以防 404
// __UIFORGE_EXPORT_BEGIN__
init = [];
common = [];
window.__uiforgeExported = {
    format: "PLAIN_JSON",
    layoutDir: "assets",
    assetDir: "assets/",
    standalonePages: [],
    folderBundles: {}
};
// __UIFORGE_EXPORT_END__

window.gameConfig = {
    gameWidth: {{CANVAS_WIDTH}},
    gameHeight: {{CANVAS_HEIGHT}},
    scaleMode: "fixedwidth",
    screenMode: "none",
    alignV: "middle",
    alignH: "center"
};
