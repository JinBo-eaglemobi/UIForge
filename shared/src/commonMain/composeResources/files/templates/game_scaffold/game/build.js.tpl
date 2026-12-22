#!/usr/bin/env node
'use strict';

/**
 * 游戏模块构建脚本（对齐 GameMania game/build.js）
 *
 * 用法:
 *   node game/build.js                 # 全量构建（main -> 各游戏模块，顺序执行）
 *   node game/build.js main            # 仅构建 main 模块 -> build/main.min.js
 *   node game/build.js <gameName>      # 构建指定游戏模块 -> build/assets/js/<gameName>.min.js
 *   node game/build.js list            # 列出可用模块
 */

const fs = require('fs');
const path = require('path');
const { rollupPack } = require('game-lib/lib/rollup-pack');
const { buildLibrary } = require('game-lib/lib/build-library');

// 以 game/ 目录为工作基准
process.chdir(__dirname);

/** main 模块输出目录 */
const OUT_MAIN = '../build';
/** 各游戏模块输出目录 */
const OUT_GAME = '../build/assets/js';

async function buildMain() {
    await rollupPack('src/main/Main.ts', 'main', {
        minify: true,
        outDir: OUT_MAIN,
        tsconfig: 'src/main/tsconfig.json',
        sourcemap: 'hidden'
    });
}

async function packGame(name) {
    if (!fs.existsSync(OUT_GAME)) {
        fs.mkdirSync(OUT_GAME, { recursive: true });
    }
    await buildLibrary(
        { src: { globs: [`src/${name}/**/*.ts`] }, outName: name, dist: OUT_GAME },
        { js: { isMinify: true, namespace: name, tslib: true } },
        `src/${name}/tsconfig.json`
    );
    fs.rmSync(path.resolve(OUT_GAME, `${name}.d.ts`), { force: true });
}

// 动态发现游戏目录（排除 main，所有内置 AI 生成的游戏代码目录均自动纳入）
const games = fs.existsSync('src')
    ? fs.readdirSync('src', { withFileTypes: true })
        .filter(dirent => dirent.isDirectory() && dirent.name !== 'main')
        .map(dirent => dirent.name)
    : [];

async function main() {
    const args = process.argv.slice(2);
    if (args.length === 1 && args[0] === 'list') {
        console.log(`可用模块 (${games.length + 1}): main${games.length ? ', ' + games.join(', ') : ''}`);
        return;
    }

    const targets = args.length > 0 ? args : ['main', ...games];

    for (const target of targets) {
        console.log(`\n========== 开始构建: ${target} ==========`);
        if (target === 'main') {
            await buildMain();
        } else if (games.includes(target)) {
            await packGame(target);
        } else {
            console.error(`未知构建目标: ${target}（可用: main${games.length ? ', ' + games.join(', ') : ''}）`);
            process.exit(1);
        }
    }
    console.log(`\n构建完成，共 ${targets.length} 个模块`);
}

main().catch(err => {
    console.error('构建失败:', err);
    process.exit(1);
});
