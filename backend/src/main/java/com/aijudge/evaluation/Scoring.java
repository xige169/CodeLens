package com.aijudge.evaluation;

import java.math.*;

public final class Scoring {
    public record Summary(int normalPassed, int normalTotal, int boundaryPassed, int boundaryTotal) {}
    public record Scores(BigDecimal correctness, BigDecimal boundary, Integer logic, Integer quality) {
        public BigDecimal total() {
            if (logic == null || quality == null) return null;
            return correctness.add(boundary).add(BigDecimal.valueOf(logic + quality));
        }
    }

    public static Scores score(Summary tests, boolean compileFailed, Integer logic, Integer quality) {
        if (compileFailed) return new Scores(null,null,null,null);
        if (logic != null && (logic < 0 || logic > 20) || quality != null && (quality < 0 || quality > 10))
            throw new IllegalArgumentException("评分越界");
        return new Scores(points(50,tests.normalPassed,tests.normalTotal),
                points(20,tests.boundaryPassed,tests.boundaryTotal),logic,quality);
    }

    private static BigDecimal points(int weight, int passed, int total) {
        return BigDecimal.valueOf((long) weight * passed).divide(BigDecimal.valueOf(total),2,RoundingMode.HALF_UP);
    }
}
