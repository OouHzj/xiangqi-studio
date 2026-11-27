# shared —— 桌面/安卓共用算法层

约束：**纯 Java 11**，不 import `android.*`、`javafx.*`、`java.awt.*`、`javax.swing.*`、`org.sqlite.*`、`ai.onnxruntime.*`。

## 包

### `chaos`

乱走棋的纯算法部分：

- `Candidate`：一条候选着法（uci、scoreCp、mateIn、depth、pv、rank）。
- `ChaosConfig`：人格、Top-K、最大损失、温度、最优保底、guard、动态、种子。
- `ChaosDecision`：选中的着法、排名、损失、原因、是否建议 guard。
- `ChaosSelector`：过滤 → 权重 → 采样；不依赖引擎/棋盘实现。
- `ChaosStats`：正着/次优/第三使用率、平均/最大损失、估算 Elo 差。

### `uci`

- `UciCommand`：`uci`/`isready`/`setoption`/`position`/`go`/`stop`/`quit` 的构造。
- `UciInfo`：解析 `info depth ... multipv ... score cp/mate ... pv ...`。
- `MultiPvCollector`：按 multipv 归并最后一轮，输出 `List<Candidate>`。

## 测试

`shared/test` 下纯 JVM 测试；不依赖 Android。用 JDK 21 编译（`--release 11`），JUnit 5 或自带断言运行器。

## 设计原则

- 选择器只做“给定候选与配置 → 决策”，不直接读引擎、不直接改棋盘；平台层负责合法性、guard 搜索与落子。
- 同一 seed + 同一候选集必须复现同一决策，便于复盘与回归。
- 默认配置以“棋力损失 ≤ 50 Elo”为目标，具体由自对弈标定校准。
