package com.aijudge.llm;

import com.aijudge.evaluation.Standards;
import com.aijudge.judge.*;
import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class MockLlmClient implements LlmClient {
    private final JsonMapper json;
    private final Fixtures fixtures;
    private final Standards standards;

    public MockLlmClient(JsonMapper json, Fixtures fixtures, Standards standards) {
        this.json=json;
        this.fixtures=fixtures;
        this.standards=standards;
    }

    public Response complete(Request request) {
        var match = fixtures.match(request.snapshot(), request.source());
        if (match.isEmpty()) return new Response(404,"没有对应的模拟反馈");
        var e = match.get();
        List<Issue> issues = new ArrayList<>();
        var failed = request.result().cases().stream().filter(t -> !Set.of("AC","NOT_RUN").contains(t.verdict()))
                .map(JudgeExecutor.Trial::caseId).toList();
        String excerpt = request.source().lines().toList().get(e.line()-1).strip();
        if (!"NONE".equals(e.subtype())) {
            var category = standards.categories.entrySet().stream().filter(c -> c.getValue().subtypes().containsKey(e.subtype()))
                    .findFirst().orElseThrow().getKey();
            issues.add(new Issue(category,e.subtype(),e.line(),e.line(),excerpt,failed,e.reason(),e.suggestion(),0.95));
        }
        if (e.extraStyle()) issues.add(new Issue("STYLE_ERROR","NAMING_ISSUE",6,6,
                request.source().lines().toList().get(5).strip(),List.of(),"变量 x 用途不清晰","用有意义的名称替代 x",0.8));
        var marks = new LinkedHashMap<String,Mark>();
        if (!request.result().verdict().equals("CE")) {
            Standards.METRICS.forEach((name,m) -> {
                boolean loss = m.dimension().equals("logic") ? !failed.isEmpty() : e.kind().equals("STYLE") || e.extraStyle();
                marks.put(name,new Mark(loss ? m.max()/2 : m.max(),m.title()+"，参见第 "+e.line()+" 行。"+e.reason()));
            });
        }
        var review = new Review(marks,issues,new Feedback(e.reason(),List.of(),List.of(e.suggestion())));
        String text = json.writeValueAsString(review);
        return new Response(200,json.writeValueAsString(Map.of("choices",List.of(Map.of("message",Map.of("content",text))))));
    }
}
