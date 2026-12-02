package com.sojourners.chess.manual;

import com.sojourners.chess.model.ManualRecord;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Loss from the mover's point of view, using consecutive red-relative evaluations. */
public record ReviewLoss(int ply, String move, boolean red, long loss) {
    public static List<ReviewLoss> from(List<ManualRecord> line, boolean redStarts) {
        List<ReviewLoss> losses = new ArrayList<>();
        // A desktop record's root may carry a synthetic zero for the opening chart.
        for (int ply = 2; ply < line.size(); ply++) {
            Integer before = line.get(ply - 1).getScore(), after = line.get(ply).getScore();
            if (before == null || after == null) continue;
            boolean red = (ply % 2 == 1) == redStarts;
            long loss = red ? (long) before - after : (long) after - before;
            if (loss > 0) losses.add(new ReviewLoss(ply, line.get(ply).getCnMove(), red, loss));
        }
        losses.sort(Comparator.comparingLong(ReviewLoss::loss).reversed());
        return losses;
    }
    @Override public String toString() {
        return "第 " + ply + " 手 · " + (red ? "红" : "黑") + " · " + move + " · 失分 " + loss;
    }
}
