# 安卓连线识别依赖

- 棋盘模型来自 https://github.com/sojourners/public-Xiangqi 的 `src/main/resources/model/yolov11.onnx`。模型与该项目桌面端使用的文件相同，SHA-256 为 `099c4ef0cbfbd07f680037bb1aabf59024f5c0243964b36aeec7c7a57f7213e1`。上游仓库的 GPL-3.0 文本随包提供。
- 推理使用 Microsoft ONNX Runtime Android 1.19.2，来自 Maven Central 的 `com.microsoft.onnxruntime:onnxruntime-android:1.19.2`。MIT 许可和第三方声明随包提供。
