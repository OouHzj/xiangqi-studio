# 象棋工作室

Android 和桌面中国象棋分析工具。支持棋谱导入、分支与注释、复盘、开局库和本地引擎。Android 支持红黑独立引擎托管、局面编辑、棋谱 ZIP 备份及屏幕棋盘识别。连线用于本地或明确允许辅助的练习。

- `android/` — Android 应用及宿主机测试
- `desktop/` — JavaFX 桌面应用
- `shared/` — 两端共享的 UCI 协议与引擎候选选择逻辑

## Android 3.5 棋谱研习

在主界面打开菜单，选择「棋谱研习」。

- **从当前局面推演**会打开独立棋盘。可以退一步试别的走法，在同一局面下切换变着，也可以把所有分支另存成一份棋谱。「猜这条变着」可立即练习刚走的分支，关闭后回到推演位置。
- **猜当前变着**可以选执红或执黑。从棋谱起始局面开始，对手按当前选中的变着自动应手。猜错可以重试，也可以提示起点或演示答案。完成后会显示第一次就独立猜中的手数。
- **一步杀**内置三种局形，每种都有红先和黑先，共六题。走棋后按将军和对手全部合法应手判题。每道题会在本机记录「已独立解出」或「待复习」。

研习功能参考了 ElephantChess 的解题玩法和 public-Xiangqi 的局面研究工作流，判题与分支重放复用本项目的棋规和棋谱树。[ElephantChess](https://github.com/benckx/elephantchess) · [public-Xiangqi 使用手册](https://github.com/sojourners/public-Xiangqi/blob/master/MANUAL.md)

## 桌面与手机互通（3.5.1）

桌面沿用 public-Xiangqi 的 JavaFX 重构版。红黑引擎托管、UCI/UCCI 引擎管理、局面编辑、分析曲线、库招和桌面连线仍在原入口。首次运行即可使用内置 Java 引擎，可在引擎列表切换到自己配置的 Windows 版皮卡鱼。库招表可以按分数或胜率排序。

- 在「棋谱 → 打开棋谱」打开手机导出的 HSH，在「另存为棋谱」选 HSH 传回手机。这个格式保留起始局面、红黑先手、各条变着、着法注释和手机库招标记。赛事资料与整局评估仍用桌面原生 TXQ 保存。
- 「研习」支持从当前局面另开棋盘、保存分支、执红或执黑猜当前变着，以及六道离线一步杀。猜招和判杀共用 Android 的棋规代码。两端各自记录练习成绩。「复盘失分」按相邻两手已记录的红方视角评估找出失分，选中一项回到落子之前。较早桌面版本在翻盘时保存的评分可用棋谱打分重新计算。
- 在「研习」菜单备份 HSH、PGN 或恢复手机的 ZIP。恢复到已有棋谱的目录时会给重名文件加序号。桌面连线按上游手册选择目标窗口，Android 连线使用系统录屏授权。[public-Xiangqi 手册](https://github.com/sojourners/public-Xiangqi/blob/master/MANUAL.md)

## 从源码构建

Android 需要 PowerShell 7、Python 3、JDK 21、Android SDK Platform 37 和 Build Tools 37.0.0。先准备 ARM64 连线模型和运行库，再构建含 Java 棋力引擎的 APK，用自己的证书签名。准备脚本会校验两份上游文件的 SHA-256，也可用 `-ModelFile` 和 `-AarFile` 指定已下载的文件。

```powershell
pwsh -File tools/setup-android-vision.ps1
pwsh -File tools/build-android.ps1 -Sdk "D:/Android/sdk" -Jdk "D:/Java/jdk-21" -Python "D:/Python/python.exe" -NoSign
```

在仓库根目录用 JDK 可单独运行研习回归。

```powershell
New-Item -Type Directory -Force build/study-tests | Out-Null
javac --release 11 -encoding UTF-8 -sourcepath "android/src;android/hosttest;shared/src/main/java" -d build/study-tests android/hosttest/hsh/ou/zz/StudySessionTest.java
java -cp build/study-tests hsh.ou.zz.StudySessionTest
```

桌面需要 JDK 21、Maven、Git Bash。首次构建使用 `-Online` 下载依赖，`-PublicSource` 运行公开仓库自带数据可验证的测试。完整开发环境另有历史对照样本和深层训练库。连线使用上面的模型准备步骤，构建脚本会把模型放入 `dist/model`。

```powershell
pwsh -File tools/build-desktop.ps1 -Jdk "D:/Java/jdk-21" -MavenBin "D:/maven/bin" -Bash "D:/Git/bin/bash.exe" -Online -PublicSource
pwsh -File tools/package-desktop.ps1 -Jdk "D:/Java/jdk-21"
```

公开源码包包含标准开局库和自绘扁平皮肤。随本地签名版使用的训练库、设备资料、第三方识别模板、测试快照和签名材料属于本地构建输入。Windows 独立运行包的入口是 `XiangqiStudio.exe`，发送给他人时请打包整个 `XiangqiStudio` 文件夹。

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
