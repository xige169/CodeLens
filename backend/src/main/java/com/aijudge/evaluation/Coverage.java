package com.aijudge.evaluation;

import java.math.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** One strategy and one experiment round, using the frozen human-labelled sample list. */
public record Coverage(int total, int compileErrors, int eligible, int valid, int diagnosticSamples,
                       int validDiagnoses, BigDecimal eligiblePercent, BigDecimal allPercent) {
    public record Sample(long id, boolean compileFailed, boolean diagnosticLabel) {}
    public record Attempt(long sampleId, long evaluationId, boolean scoreValid, boolean diagnosticValid, boolean simulated) {}

    public static Coverage compute(List<Sample> samples, List<Attempt> attempts) {
        var latest = attempts.stream().filter(a -> !a.simulated).collect(Collectors.toMap(
                Attempt::sampleId,Function.identity(),(a,b) -> a.evaluationId>b.evaluationId?a:b));
        var unique=samples.stream().collect(Collectors.toMap(Sample::id,Function.identity()));
        int eligible=0, valid=0, labelled=0, diagnosed=0;
        for (var sample : unique.values()) {
            var result=latest.get(sample.id);
            if (!sample.compileFailed) {
                eligible++;
                if (result!=null && result.scoreValid) valid++;
            }
            if (sample.diagnosticLabel) {
                labelled++;
                if (result!=null && result.diagnosticValid) diagnosed++;
            }
        }
        int total=unique.size();
        return new Coverage(total,total-eligible,eligible,valid,labelled,diagnosed,percent(valid,eligible),percent(valid,total));
    }

    private static BigDecimal percent(int n, int total) {
        return total==0?null:BigDecimal.valueOf(n*100L).divide(BigDecimal.valueOf(total),2,RoundingMode.HALF_UP);
    }
}
