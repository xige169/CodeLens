package com.aijudge.problem;

import jakarta.validation.constraints.*;

public record Problem(long id, long teacherId, String title, String description, String difficulty,
                      String inputSpec, String outputSpec, String referenceCode, int timeLimitMs, int memoryMb,
                      String status, int revision, String fixtureCode) {
    @io.swagger.v3.oas.annotations.media.Schema(name="ProblemInput")
    public record Input(@NotBlank @Size(max=200) String title, @NotBlank @Size(max=15000) String description,
                        @NotBlank @Size(max=20) String difficulty, @NotBlank @Size(max=8000) String inputSpec,
                        @NotBlank @Size(max=8000) String outputSpec, @Min(100) @Max(10000) Integer timeLimitMs,
                        @Min(64) @Max(512) Integer memoryMb) {}

    public record Reference(@NotBlank @Size(max=65536) String referenceCode) {}
    public record Status(@NotNull @Pattern(regexp="PUBLISHED|OFFLINE") String status) {}

    public record View(long id, String title, String description, String difficulty, String inputSpec,
                       String outputSpec, int timeLimitMs, int memoryMb, String status, int revision) {}

    public View view() {
        return new View(id,title,description,difficulty,inputSpec,outputSpec,timeLimitMs,memoryMb,status,revision);
    }
}
