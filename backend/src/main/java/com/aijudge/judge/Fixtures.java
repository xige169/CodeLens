package com.aijudge.judge;

import com.aijudge.testcase.TestCase;
import com.aijudge.problem.Problem;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.stream.Stream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class Fixtures {
    public record Task(String code, String title, String description, String inputSpec, String outputSpec,
                       List<TestCase.Input> cases, List<Example> examples) {}
    public record Example(String kind, String source, List<String> outputs, String subtype,
                          String reason, String suggestion, int line, boolean extraStyle) {}

    private final List<Task> tasks;
    public Fixtures(JsonMapper json) throws IOException {
        tasks = List.of(json.readValue(new ClassPathResource("mock/fixtures.json").getContentAsByteArray(),Task[].class));
    }
    public List<Task> tasks() { return tasks; }
    public static String hash(String source) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public Stream<Example> examples(Problem problem) {
        if (problem.revision() != 2) return Stream.empty();
        return tasks.stream().filter(t -> t.code.equals(problem.fixtureCode())).flatMap(t -> t.examples.stream());
    }

    public Optional<Example> match(JudgeExecutor.Snapshot s, String source) {
        String digest = hash(source);
        return examples(s.problem()).filter(e -> hash(e.source).equals(digest)).findFirst();
    }
}
