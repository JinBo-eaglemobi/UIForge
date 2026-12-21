---
description: Gradle 依赖管理、版本生成 (ProjectConfig)、GitHub Actions CI 发布、Android 签名与环境脚本规范
globs: ["*.gradle.kts", "gradle/**", ".github/workflows/**", "gradle.properties", "shared/**/scripts/**"]
---

# 代码生成、版本与发布 CI

> **按需加载触发说明**：当涉及 `ProjectConfig.kt` 版本生成、GitHub Actions 发布 Tag（`.github/workflows/release.yml`）、Android 签名配置提示、依赖管理（`gradle/libs.versions.toml`）、本地抠图 Python 脚本、桌面端 JVM 启动参数（`app.vmoptions`）、Git 提交规范或项目参考文档查阅时，必须读取并遵循本规范。

- **版本生成**：`shared/build.gradle.kts` 的 `generateProjectConfig` 任务在构建时生成 `shared/build/generated/.../ProjectConfig.kt`（提供 `ProjectConfig.VERSION`），勿手动编辑。版本号推导链：`-PversionName=x.y.z` > `GITHUB_REF_NAME` > `git describe --tags` > `1.0.0`。
- **本地桌面端构建与运行 (`:desktopApp`)**：
  - 直接运行：`./gradlew :desktopApp:run`
  - 免安装绿色版（内置精简版 JRE，产物位于 `desktopApp/build/compose/binaries/main/app/`）：`./gradlew :desktopApp:createDistributable`
  - 原生安装包（MSI/EXE/DMG，产物位于 `desktopApp/build/compose/binaries/main/msi/`、`exe/`、`dmg/`）：`./gradlew :desktopApp:packageDistributionForCurrentOS`
  - Inno Setup 安装包（需本机安装 Inno Setup 6，产物位于 `desktopApp/build/compose/binaries/main/inno/UIForge-Setup-<version>.exe`）：`./gradlew :desktopApp:packageInnoSetup`（脚本位于 `scripts/installer/uiforge.iss`）
  - 独立 Fat Jar（产物位于 `desktopApp/build/compose/jars/`）：`./gradlew :desktopApp:packageUberJarForCurrentOS`
- **CI 按需发布与发版步骤**：`.github/workflows/release.yml` 通过 Git Tag 触发（也支持 `workflow_dispatch`）：
  | 标签格式 | 触发行为 | 生成产物 |
  | :--- | :--- | :--- |
  | `v1.0.0` | 全平台构建 | Win (Inno Setup 安装包 `UIForge-Setup-*.exe`, .msi, .jar, `UIForge-Windows-Portable.zip`), Mac (.dmg, .jar, `UIForge-macOS-Portable.zip`), Android (.apk) |
  | `v1.0.0-win` | 仅 Windows | Inno Setup 安装包 (`UIForge-Setup-*.exe`), .msi, .jar, `UIForge-Windows-Portable.zip`（内置精简 JRE） |
  | `v1.0.0-mac` | 仅 macOS | .dmg, .jar, `UIForge-macOS-Portable.zip` |
  | `v1.0.0-android` | 仅 Android | .apk（未签名测试版） |
  - 发版步骤：确认代码已提交并推送 ➔ 本地打标签（如 `git tag v1.0.1-win`）➔ 推送标签（`git push origin v1.0.1-win`）➔ 在 GitHub **Actions** 查看进度（异常时在 `FAILED` 标识上方查看日志）➔ 构建完成后在 **Releases** 下载产物。
- **Android 签名提示**：`gradle.properties` 中的 `KEY_STORE_*` 属性与根目录 `app.jks` 未接入任何构建脚本，CI 产出未签名测试 APK；勿在文档或代码中复制这些签名配置值。
- **依赖管理**：统一使用 Version Catalog（`gradle/libs.versions.toml`），仓库源配置为 Aliyun 镜像 + `mavenLocal`，新增依赖走 Catalog 并显式声明版本。
- **环境与辅助资料**：
  - 抠图依赖本地 Python 环境（`rembg`/`pillow`），脚本位于 `shared/src/commonMain/composeResources/files/scripts/remove_bg.py`（应用内置自检与安装）；
  - 桌面端运行时读取 `~/.uiforge/app.vmoptions` 覆盖 JVM 参数；
  - 单 `master` 分支，提交信息遵循 Conventional Commits 且描述用中文（如 `feat(workspace): 重构旋转按钮组件支持双状态独立配置`）；
  - 参考文档：`README.md`（注意其中 wasm 命令已过时）、`shared/src/commonMain/composeResources/files/HELP.md`。
