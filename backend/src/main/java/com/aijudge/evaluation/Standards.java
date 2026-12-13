package com.aijudge.evaluation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/v1")
public class Standards {
    public static final String VERSION = "1.0";
    public static final String PROMPT = "1.0";
    public record Category(String name, Map<String,String> subtypes) {}
    public record Metric(String dimension, String title, int max) {}
    public static final Map<String,Metric> METRICS = Map.of(
            "algorithm",new Metric("logic","算法思路",8), "control",new Metric("logic","控制流程",6),
            "data",new Metric("logic","数据处理",6), "naming",new Metric("quality","命名与可读性",3),
            "format",new Metric("quality","编码规范",2), "structure",new Metric("quality","结构与可维护性",3),
            "brevity",new Metric("quality","简洁性",2));
    public final Map<String,Category> categories;
    final String prompt;

    public Standards(JsonMapper json) throws IOException {
        categories = json.readValue(new ClassPathResource("prompts/categories.json").getContentAsByteArray(),
                new TypeReference<Map<String,Category>>() {});
        var current = new HashMap<>(rubric());
        current.put("categories",categories);
        editions.put(VERSION,json.convertValue(current,Edition.class));
        var resolver = new org.springframework.core.io.support.PathMatchingResourcePatternResolver();
        for (var file : resolver.getResources("classpath*:standards/*.json")) {
            var archive = json.readValue(file.getContentAsByteArray(),Edition.class);
            if (editions.putIfAbsent(archive.version(),archive)!=null)
                throw new IOException("重复规则版本 " + archive.version());
        }
        prompt = new ClassPathResource("prompts/review.txt").getContentAsString(StandardCharsets.UTF_8);
    }

    public record Edition(String version, Map<String,Metric> metrics, Map<String,Integer> weights,
                          String correctness, String boundary, String compileFailure,
                          Map<String,Category> categories) {}

    private final Map<String,Edition> editions = new HashMap<>();

    @GetMapping("/error-categories")
    public Map<String,Object> categories(@RequestParam(required=false) String version) {
        var rules = com.aijudge.common.Errors.found(edition(version));
        return Map.of("version", rules.version(), "categories", rules.categories());
    }

    Edition edition(String version) {
        return editions.get(version == null ? VERSION : version);
    }

    public Map<String,Object> categories() { return Map.of("version",VERSION,"categories",categories); }

    @GetMapping("/evaluation-standards")
    public Map<String,Object> rubric(@RequestParam(required=false) String version) {
        var rules = com.aijudge.common.Errors.found(edition(version));
        return Map.of("version",rules.version(),"metrics",rules.metrics(),"weights",rules.weights(),
                "correctness",rules.correctness(),"boundary",rules.boundary(),"compileFailure",rules.compileFailure());
    }

    public Map<String,Object> rubric() {
        return Map.of("version",VERSION, "metrics",METRICS,
                "weights",Map.of("correctness",50,"boundary",20,"logic",20,"quality",10),
                "correctness","普通用例通过率","boundary","边界用例通过率仅作为边界意识的代理指标",
                "compileFailure","只做诊断与反馈，不计数值分");
    }
}
