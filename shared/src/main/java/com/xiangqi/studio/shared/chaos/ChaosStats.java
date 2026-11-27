package com.xiangqi.studio.shared.chaos;

import java.util.Locale;

/**
 * 一局/一段时间的乱走统计。Elo 估算只是线性占位，最终以自对弈标定报告为准。
 */
public final class ChaosStats {

    private int total;
    private int bestCount;
    private int secondCount;
    private int thirdCount;
    private int otherCount;
    private int guardFallbacks;
    private long lossSum;
    private int lossMax;

    public void record(ChaosDecision d) {
        if (d == null || !d.hasMove()) {
            return;
        }
        total++;
        int rank = d.rank();
        if (rank == 1) {
            bestCount++;
        } else if (rank == 2) {
            secondCount++;
        } else if (rank == 3) {
            thirdCount++;
        } else {
            otherCount++;
        }
        int loss = Math.max(0, d.lossCp());
        lossSum += loss;
        if (loss > lossMax) {
            lossMax = loss;
        }
    }

    public void recordGuardFallback() {
        guardFallbacks++;
    }

    public void reset() {
        total = 0;
        bestCount = 0;
        secondCount = 0;
        thirdCount = 0;
        otherCount = 0;
        guardFallbacks = 0;
        lossSum = 0;
        lossMax = 0;
    }

    public int total() {
        return total;
    }

    public int secondCount() {
        return secondCount;
    }

    public int thirdCount() {
        return thirdCount;
    }

    public double averageLoss() {
        return total == 0 ? 0.0d : (double) lossSum / total;
    }

    /** 占位估算：平均每 1cp 损失按 0.35 Elo 计。标定后替换。 */
    public double estimatedEloDelta() {
        return -averageLoss() * 0.35d;
    }

    public String summary() {
        if (total == 0) {
            return "n=0";
        }
        // avgLoss=0 时 estimatedEloDelta() 是 -0.0，%+.0f 会打出 "estElo=-0"（界面真出现过）。
        // 这里把"四舍五入后就是 0"的结果归成 +0.0，别让负零漏到界面上。
        double elo = estimatedEloDelta();
        if (elo > -0.5d && elo < 0.5d) {
            elo = 0.0d;
        }
        return String.format(Locale.US,
                "n=%d best=%.0f%% second=%.0f%% third=%.0f%% other=%.0f%% avgLoss=%.1fcp maxLoss=%dcp guardFallback=%d estElo=%+.0f",
                total,
                100.0d * bestCount / total,
                100.0d * secondCount / total,
                100.0d * thirdCount / total,
                100.0d * otherCount / total,
                averageLoss(), lossMax, guardFallbacks, elo);
    }
}
