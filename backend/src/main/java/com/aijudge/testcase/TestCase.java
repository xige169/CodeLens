package com.aijudge.testcase;

import jakarta.validation.constraints.*;

public record TestCase(long id, long problemId, String inputData, String expectedOutput, String kind,
                       boolean visible, String feature) {
    @io.swagger.v3.oas.annotations.media.Schema(name="TestCaseInput")
    public record Input(@NotNull @Size(max=65536) String inputData, @NotNull @Size(max=65536) String expectedOutput,
                        @NotNull @Pattern(regexp="NORMAL|BOUNDARY") String kind, @NotNull Boolean visible,
                        @Size(max=120) String feature) {}
}
