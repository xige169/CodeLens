package com.aijudge.evaluation;

import com.aijudge.judge.Fixtures;
import com.aijudge.judge.JudgeExecutor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

class BenchmarkTest {
    private static final Path ROOT = Path.of("..", "benchmark", "v1");
    private final JsonMapper json = JsonMapper.builder().build();

    private JsonNode read(String file) throws IOException {
        return json.readTree(Files.readString(ROOT.resolve(file)));
    }

    @Test
    void sharedRubricAndDictionaryMatchTheAnnotationForm() throws IOException {
        var standards = new Standards(json);
        var expected = new HashMap<>(standards.rubric());
        expected.put("categories", standards.categories);
        assertThat(read("standards.json")).isEqualTo(json.readTree(json.writeValueAsString(expected)));
    }

    @Test
    void measuredEvidenceMatchesJudgeAndCoverageInputs() throws IOException {
        var manifest = read("manifest.json");
        for (String name : manifest.path("sha256").propertyNames()) {
            assertThat(Fixtures.hash(Files.readString(ROOT.resolve(name)))).as(name)
                    .isEqualTo(manifest.path("sha256").path(name).asString());
        }
        var problems = new HashMap<Long,JsonNode>();
        for (var problem : read("problems.json")) problems.put(problem.path("id").asLong(), problem);
        var samples = new HashMap<Long,JsonNode>();
        for (String line : Files.readAllLines(ROOT.resolve("samples.jsonl"))) {
            var sample = json.readTree(line);
            assertThat(samples.put(sample.path("sampleId").asLong(),sample)).isNull();
        }
        var cohort = new ArrayList<Coverage.Sample>();
        for (String line : Files.readAllLines(ROOT.resolve("evidence.jsonl"))) {
            var evidence = json.readTree(line);
            long id = evidence.path("sampleId").asLong();
            var source = samples.remove(id);
            assertThat(Fixtures.hash(source.path("sourceCode").asString()))
                    .isEqualTo(evidence.path("sourceSha256").asString());
            var cases = problems.get(source.path("problemId").asLong()).path("cases");
            assertThat(evidence.path("cases").size()).isEqualTo(cases.size());
            boolean ce = evidence.path("compileFailed").asBoolean();
            cohort.add(new Coverage.Sample(id, ce, false));
            for (var trial : evidence.path("cases")) {
                var verdict = trial.path("verdict").asString();
                if (ce) {
                    assertThat(verdict).isEqualTo("NOT_RUN");
                } else if (verdict.equals("AC") || verdict.equals("WA")) {
                    var test = cases.get(trial.path("caseId").asInt()-1);
                    assertThat(JudgeExecutor.compare(test.path("expectedOutput").asString(),
                            trial.path("actualOutput").asString())).as("sample %s",id).isEqualTo(verdict);
                } else {
                    assertThat(verdict).isIn("RE","TLE");
                }
            }
        }
        assertThat(samples).isEmpty();
        var counts = Coverage.compute(cohort, List.of());
        assertThat(problems).hasSize(50);
        assertThat(counts.total()).isEqualTo(500);
        assertThat(counts.compileErrors()).isEqualTo(50);
        assertThat(counts.eligible()).isEqualTo(450);
        assertThat(counts.diagnosticSamples()).isZero();
    }
}
