package com.aijudge.evaluation;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ScoringTest {
    @Test
    void separatesNormalAndBoundaryScores() {
        var score = Scoring.score(new Scoring.Summary(8, 10, 3, 5), false, 16, 8);
        assertThat(score.correctness()).isEqualByComparingTo("40.00");
        assertThat(score.boundary()).isEqualByComparingTo("12.00");
        assertThat(score.total()).isEqualByComparingTo("76.00");
    }
}
