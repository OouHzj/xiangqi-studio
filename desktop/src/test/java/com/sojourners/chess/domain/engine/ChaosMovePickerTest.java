package com.sojourners.chess.domain.engine;

import com.xiangqi.studio.shared.chaos.Candidate;
import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosMovePicker;
import com.xiangqi.studio.shared.chaos.ChaosContext;
import com.xiangqi.studio.shared.chaos.ChaosProfile;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChaosMovePickerTest {

    private static Candidate cp(String uci, int score, int rank) {
        return Candidate.builder(uci).scoreCp(score).rank(rank).depth(20).build();
    }

    private static List<Candidate> three() {
        List<Candidate> list = new ArrayList<Candidate>();
        list.add(cp("a0a1", 50, 1));
        list.add(cp("b0b1", 30, 2));
        list.add(cp("c0c1", 10, 3));
        return list;
    }

    @Test
    void disabledReturnsFallback() {
        ChaosMovePicker picker = new ChaosMovePicker(null);
        assertFalse(picker.enabled());
        assertEquals("h9h8", picker.pick(three(), "h9h8"));
    }

    @Test
    void picksWithinMaxLoss() {
        ChaosConfig cfg = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(10).bestFloor(0.0d).seed(1L).build();
        ChaosMovePicker picker = new ChaosMovePicker(cfg);
        picker.setContext(ChaosContext.of(50, 10));
        for (int i = 0; i < 200; i++) {
            assertEquals("a0a1", picker.pick(three(), "fallback"));
        }
        assertEquals(200, picker.stats().total());
        assertEquals(0, picker.stats().secondCount());
        assertEquals(0, picker.stats().thirdCount());
    }

    @Test
    void recordsStatsAndCanPickSecondOrThird() {
        ChaosConfig cfg = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(40).bestFloor(0.0d).temperature(20.0d)
                .guard(false).dynamic(false).openingBoost(false).antiRepeat(false)
                .seed(42L).build();
        ChaosMovePicker picker = new ChaosMovePicker(cfg);
        picker.setContext(ChaosContext.of(50, 10));
        for (int i = 0; i < 500; i++) {
            String move = picker.pick(three(), "fallback");
            assertTrue("a0a1".equals(move) || "b0b1".equals(move) || "c0c1".equals(move));
        }
        assertEquals(500, picker.stats().total());
        assertTrue(picker.stats().secondCount() > 0 || picker.stats().thirdCount() > 0);
        assertNotNull(picker.lastDecision());
        assertTrue(picker.lastDecision().lossCp() <= 40);
    }

    @Test
    void legalMovesFilterIsRespected() {
        ChaosConfig cfg = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(40).bestFloor(0.0d).dynamic(false).openingBoost(false)
                .antiRepeat(false).seed(5L).build();
        ChaosMovePicker picker = new ChaosMovePicker(cfg);
        picker.setContext(ChaosContext.builder()
                .evalCp(50).ply(10)
                .legalMoves(new LinkedHashSet<String>(Arrays.asList("b0b1", "c0c1")))
                .build());
        for (int i = 0; i < 200; i++) {
            String move = picker.pick(three(), "fallback");
            assertTrue("b0b1".equals(move) || "c0c1".equals(move), "illegal best leaked: " + move);
        }
    }

    @Test
    void emptyCandidatesFallBack() {
        ChaosConfig cfg = ChaosConfig.builder(ChaosProfile.BALANCED).seed(3L).build();
        ChaosMovePicker picker = new ChaosMovePicker(cfg);
        assertEquals("h9h8", picker.pick(new ArrayList<Candidate>(), "h9h8"));
        assertFalse(picker.lastDecision().hasMove());
    }

    @Test
    void pickBestRecordsGuardFallback() {
        ChaosConfig cfg = ChaosConfig.builder(ChaosProfile.BALANCED).seed(3L).build();
        ChaosMovePicker picker = new ChaosMovePicker(cfg);
        assertEquals("a0a1", picker.pickBest(three(), "fallback"));
        picker.pick(three(), "fallback");
        assertTrue(picker.stats().summary().contains(" guardFallback=1 "));
    }
}
