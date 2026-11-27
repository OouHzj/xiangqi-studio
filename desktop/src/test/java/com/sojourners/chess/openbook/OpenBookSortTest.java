package com.sojourners.chess.openbook;

import com.sojourners.chess.domain.openbook.MoveRule;
import com.sojourners.chess.model.BookData;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenBookSortTest {
    @Test
    void randomPoliciesKeepEveryMoveAndLimitPositiveShuffling() {
        var entries = new ArrayList<BookData>();
        for (int score = -240; score <= 240; score++) {
            var entry = new BookData();
            entry.setScore(score);
            entries.add(entry);
        }
        var all = new HashSet<>(entries);
        OpenBook book = BundledRepertoire.instance();
        for (int attempt = 0; attempt < 5; attempt++) {
            book.sort(entries, MoveRule.FULL_RANDOM);
            assertEquals(all, new HashSet<>(entries));
            assertEquals(all.size(), entries.size());

            book.sort(entries, MoveRule.POSITIVE_RANDOM);
            assertEquals(all, new HashSet<>(entries));
            assertTrue(entries.subList(0, 240).stream().allMatch(entry -> entry.getScore() > 0));
            List<BookData> others = entries.subList(240, entries.size());
            for (int i = 0; i < others.size(); i++) assertEquals(-i, others.get(i).getScore());
        }
    }
}
