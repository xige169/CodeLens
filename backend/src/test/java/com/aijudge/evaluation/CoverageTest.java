package com.aijudge.evaluation;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CoverageTest {
    @Test
    void ratesUseFixedEligibilityAndOneResultPerSamplePerRound() {
        var benchmark = new ArrayList<Coverage.Sample>();
        var attempts = new ArrayList<Coverage.Attempt>();
        for (int id=1;id<=500;id++) {
            benchmark.add(new Coverage.Sample(id,id>450,true));
            attempts.add(new Coverage.Attempt(id,1,id<=432 || id>450,true,false));
        }
        attempts.add(new Coverage.Attempt(1,2,true,true,false));
        attempts.add(new Coverage.Attempt(433,2,true,true,true));
        var stats = Coverage.compute(benchmark,attempts);
        assertThat(stats.total()).isEqualTo(500);
        assertThat(stats.compileErrors()).isEqualTo(50);
        assertThat(stats.eligible()).isEqualTo(450);
        assertThat(stats.valid()).isEqualTo(432);
        assertThat(stats.diagnosticSamples()).isEqualTo(500);
        assertThat(stats.validDiagnoses()).isEqualTo(500);
        assertThat(stats.eligiblePercent()).isEqualByComparingTo("96.00");
        assertThat(stats.allPercent()).isEqualByComparingTo("86.40");
    }
}
