const fs = require('fs');
const path = require('path');
const { findFilesSync } = require('game-lib/lib/util');

const sourceDir = path.join('node_modules', 'game-lib');
const targetDir = 'build';
const targetDirXml = path.join('build', 'assets', 'languages');

if (!fs.existsSync(targetDir)) {
    fs.mkdirSync(targetDir, { recursive: true });
}
if (!fs.existsSync(targetDirXml)) {
    fs.mkdirSync(targetDirXml, { recursive: true });
}

if (fs.existsSync(path.join(sourceDir, 'assets'))) {
    findFilesSync(path.join(sourceDir, 'assets')).forEach(file => {
        if (file.endsWith('_str.xml')) {
            const fileName = path.basename(file);
            const targetFile = path.join(targetDirXml, fileName);
            fs.copyFileSync(file, targetFile);
            console.log('复制xml文件', file, targetFile);
        }
    });
}

if (fs.existsSync(path.join(sourceDir, 'dist'))) {
    findFilesSync(path.join(sourceDir, 'dist')).forEach(file => {
        if (file.endsWith('.min.js')) {
            const fileName = path.basename(file);
            const targetFile = path.join(targetDir, fileName);
            if (file.includes('laya.core')) {
                let content = fs.readFileSync(file, 'utf8').toString();
                content = content.replaceAll('"viewport"', '"viewport2"');
                content = content.replace('user-scalable=no', 'user-scalable=no,viewport-fit=cover');
                content = content.replaceAll('●', '*');
                fs.writeFileSync(targetFile, content, 'utf8');
                console.log('修复min.js文件', targetFile);
            } else {
                fs.copyFileSync(file, targetFile);
            }
            console.log('复制min.js文件', file, targetFile);
        }
    });
} else {
    console.warn(`[WARN] game-lib dist 目录未找到: ${path.join(sourceDir, 'dist')}`);
}
