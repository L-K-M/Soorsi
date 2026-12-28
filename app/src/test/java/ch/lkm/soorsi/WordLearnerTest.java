package ch.lkm.soorsi;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WordLearnerTest {
    private final WordLearner learner = new WordLearner();

    @Test public void learnsThreeCaseInsensitiveObservations() {
        assertFalse(learner.record("blüemli"));
        assertFalse(learner.record("Blüemli"));
        assertTrue(learner.record("blüemli"));
        assertFalse(learner.record("blüemli"));
        assertFalse(learner.record("blüemli"));
        assertTrue(learner.record("blüemli"));
    }

    @Test public void rejectsCaseVariantsWithinOneLearningCycle() {
        assertFalse(learner.record("hello"));
        assertFalse(learner.record("hELLO"));
        assertFalse(learner.record("HELLO"));
        assertFalse(learner.record("hello"));
        assertTrue(learner.record("hello"));
    }

    @Test public void tracksInterleavedWordsIndependently() {
        assertFalse(learner.record("hello"));
        assertFalse(learner.record("world"));
        assertFalse(learner.record("hello"));
        assertFalse(learner.record("world"));
        assertTrue(learner.record("hello"));
        assertTrue(learner.record("world"));
    }

    @Test public void clearForgetsPendingCounts() {
        assertFalse(learner.record("hello"));
        assertFalse(learner.record("hello"));
        learner.clear();
        assertFalse(learner.record("hello"));
        assertFalse(learner.record("hello"));
        assertTrue(learner.record("hello"));
    }

    @Test public void invalidWordsNeverContribute() {
        String[] invalid = {
            "", "ab", "abcdefghijklmnopqrstuvwxyzabcdefg", "HELLO", "hELLO", "hello1",
            "hello123", "test@example.com", "https://example.com", "hello world",
            "hello!", "hello-world", "hello_world", "привет", "hello\n"
        };
        for (String word : invalid) {
            for (int i = 0; i < 3; i++) assertFalse(word, learner.record(word));
        }
        assertFalse(learner.record("hello"));
        assertFalse(learner.record("hello"));
        assertTrue(learner.record("hello"));
    }

    @Test public void acceptsCamelCaseBrandNames() {
        assertFalse(learner.record("iPhone"));
        assertFalse(learner.record("iPhone"));
        assertTrue(learner.record("iPhone"));
        assertFalse(learner.record("eBay"));
        assertFalse(learner.record("eBay"));
        assertTrue(learner.record("eBay"));
        assertFalse(learner.record("MacBook"));
        assertFalse(learner.record("MacBook"));
        assertTrue(learner.record("MacBook"));
    }

    @Test public void acceptsLengthLimitsAndLatinVariants() {
        String shortest = "äöü";
        String longest = "abcdefghijklmnopqrstuvwxyzéàöüäè";
        assertFalse(learner.record(shortest));
        assertFalse(learner.record(shortest));
        assertTrue(learner.record("Äöü"));
        assertFalse(learner.record(longest));
        assertFalse(learner.record(longest));
        assertTrue(learner.record(longest));
    }

    @Test public void unrecordDecrementsPendingCount() {
        assertFalse(learner.hasPending("hello"));
        assertFalse(learner.record("hello"));
        assertTrue(learner.hasPending("hello"));
        assertFalse(learner.record("hello"));
        learner.unrecord("hello");
        assertTrue(learner.hasPending("hello"));
        learner.unrecord("hello");
        assertFalse(learner.hasPending("hello"));
        // After two unrecords the count is back to zero: three fresh records graduate.
        assertFalse(learner.record("hello"));
        assertFalse(learner.record("hello"));
        assertTrue(learner.record("hello"));
    }

    @Test public void unrecordIgnoresUnknownAndIneligibleWords() {
        learner.unrecord("hello");
        assertFalse(learner.hasPending("hello"));
        learner.unrecord("ab");
        learner.unrecord("HELLO");
        learner.unrecord("");
        // No exception, no state change.
        assertFalse(learner.record("hello"));
        assertFalse(learner.record("hello"));
        assertTrue(learner.record("hello"));
    }

    @Test public void unrecordDoesNotAffectGraduatedWords() {
        assertFalse(learner.record("hello"));
        assertFalse(learner.record("hello"));
        assertTrue(learner.record("hello"));
        assertFalse(learner.hasPending("hello"));
        learner.unrecord("hello");
        assertFalse(learner.hasPending("hello"));
    }
}
