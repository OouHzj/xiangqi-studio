# 象棋工作室

Android 和桌面中国象棋分析工具。支持棋谱导入、分支与注释、复盘、开局库和本地引擎。Android 支持红黑独立引擎托管、局面编辑、棋谱 ZIP 备份及屏幕棋盘识别。连线用于本地或明确允许辅助的练习。

- `android/` — Android 应用及宿主机测试
- `desktop/` — JavaFX 桌面应用
- `shared/` — 两端共享的 UCI 协议与引擎候选选择逻辑

## 构建

Android 需要 PowerShell 7、Python 3、JDK 21、Android SDK Platform 37 和 Build Tools 37.0.0。首次可构建仅内置 Java 引擎的 unsigned APK，再用自己的证书签名。

```powershell
pwsh -File tools/build-android.ps1 -Sdk "D:/Android/sdk" -Jdk "D:/Java/jdk-21" -Python "D:/Python/python.exe" -NoSign
```

桌面需要 JDK 21、Maven、Git Bash。首次构建使用 `-Online` 允许 Maven 下载依赖，`-SkipTests` 跳过使用本机专用引擎或测试数据的套件。

```powershell
pwsh -File tools/build-desktop.ps1 -Jdk "D:/Java/jdk-21" -MavenBin "D:/maven/bin" -Bash "D:/Git/bin/bash.exe" -Online -SkipTests
```

公开源码包包含标准开局库和自绘扁平皮肤。随本地签名版使用的训练库、设备资料、第三方识别模板、测试快照和签名材料属于本地构建输入。桌面图像识别模型需要由使用者按其授权自行安装。

## Pikafish

Android 支持 Pikafish 2026-09-25、2026-09-06 和 2026-01-02，默认选择 09-25。应用可直接使用内置 Java 引擎。需要 Pikafish 时，从上游下载配套的 ARM64 UCI 可执行文件和 NNUE 权重并放到下列位置。

| 版本 | 可执行文件 | 权重 |
|---|---|---|
| 2026-09-25 | `android/libs/arm64-v8a/libpikafish.so` | `android/assets/pikafish.nnue` |
| 2026-09-06 | `android/libs/arm64-v8a/libpikafish_20260906.so` | 同一个 `pikafish.nnue` |
| 2026-01-02 | `android/libs/arm64-v8a/libpikafish_20260102.so` | `android/assets/pikafish-20260102.nnue` |

[皮卡鱼官网](https://www.pikafish.com/) · [Pikafish GitHub 发布](https://github.com/official-pikafish/Pikafish/releases) · [NNUE 权重条款](https://www.pikafish.com/list.html)

## 许可

项目源码采用 GPL-3.0，参见 [LICENSE](LICENSE)。桌面端基于 [sojourners/public-Xiangqi](https://github.com/sojourners/public-Xiangqi)。Pikafish 的代码和 NNUE 权重适用各自的上游条款。
