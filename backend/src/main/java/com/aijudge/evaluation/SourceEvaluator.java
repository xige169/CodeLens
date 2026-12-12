package com.aijudge.evaluation;

import com.aijudge.evaluation.Diagnosis.*;
import com.aijudge.evaluation.HybridEvaluator.*;
import com.aijudge.llm.LlmClient.*;
import com.aijudge.problem.Problem;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import static com.aijudge.evaluation.Diagnosis.check;

/** The blind baseline has no access to test cases, compiler output, eligibility or labels. */
final class SourceEvaluator {
    interface Chat {
        Response complete(String body) throws Exception;
    }

    record Finding(String category, String subtype, Integer startLine, Integer endLine, String excerpt,
                   String reason, String suggestion, Double confidence, Boolean potential) {}
    record Prediction(BigDecimal correctness, BigDecimal boundary, Map<String, Mark> marks,
                      List<Finding> issues, Feedback feedback) {}

    private final Standards standards;
    private final JsonMapper json;
    private final Chat chat;
    private final String model;
    final String prompt;

    SourceEvaluator(Standards standards, JsonMapper json, Chat chat, String model) throws IOException {
        this.standards = standards;
        this.json = json;
        this.chat = chat;
        this.model = model;
        this.prompt = new ClassPathResource("prompts/source-only.txt").getContentAsString(StandardCharsets.UTF_8);
    }

    Outcome evaluate(Problem.Input problem, String reference, String source) {
        var payload = Map.of("problem",problem, "reference",reference, "source",source,
                "standards",standards.rubric(), "categories",standards.categories());
        String body = json.writeValueAsString(Map.of("model",model, "temperature",0,
                "response_format",Map.of("type","json_object"), "messages",List.of(
                Map.of("role","system","content",prompt),
                Map.of("role","user","content",json.writeValueAsString(payload)))));
        long start = System.nanoTime();
        String raw = null, status = "CALL_FAILED";
        try {
            Response response = chat.complete(body);
            raw = response.body();
            status = "HTTP_"+response.status();
            check(response.status()==200);
            status = "INVALID_RESPONSE";
            String content = json.readTree(raw).path("choices").path(0).path("message").path("content").asString();
            Prediction p = json.readerFor(Prediction.class).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(content);
            var tags = predictions(source, p.issues());
            boolean predictedCe = tags.getFirst().category().equals("COMPILE_ERROR");
            var review = new Review(p.marks(),List.of(),p.feedback());
            HybridEvaluator.validateReview(review, predictedCe);
            if (predictedCe) check(p.correctness()==null && p.boundary()==null);
            else {
                points(p.correctness(),50);
                points(p.boundary(),20);
            }
            var scores = new Scoring.Scores(p.correctness(),p.boundary(),
                    predictedCe ? null : HybridEvaluator.sum(review,"logic"),
                    predictedCe ? null : HybridEvaluator.sum(review,"quality"));
            return new Outcome(scores,review,tags,new Call(model,body,raw,elapsed(start),"OK"));
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            return new Outcome(new Scoring.Scores(null,null,null,null),null,List.of(),
                    new Call(model,body,raw,elapsed(start),status));
        }
    }

    private static long elapsed(long start) { return (System.nanoTime()-start)/1_000_000; }

    private static void points(BigDecimal value, int max) {
        check(value!=null && value.signum()>=0 && value.compareTo(BigDecimal.valueOf(max))<=0 &&
                value.stripTrailingZeros().scale()<=2);
    }

    private List<Tag> predictions(String source, List<Finding> issues) {
        check(issues!=null && issues.size()<=40);
        var lines = source.lines().toList();
        var tags = new ArrayList<Tag>();
        boolean primary = false;
        for (var f : issues) {
            var category = standards.categories.get(f.category());
            check(category!=null && category.subtypes().containsKey(f.subtype()) && !f.category().equals("NO_ERROR"));
            check(f.potential()!=null && f.confidence()!=null && f.confidence()>=0 && f.confidence()<=1);
            check(f.startLine()>=1 && f.endLine()>=f.startLine() && f.endLine()<=lines.size());
            check(!f.excerpt().isBlank() && String.join("\n",lines.subList(f.startLine()-1,f.endLine())).contains(f.excerpt()));
            check(!f.reason().isBlank() && !f.suggestion().isBlank());
            boolean first = !primary && !f.potential();
            check(!f.category().equals("COMPILE_ERROR") || first ||
                    (primary && tags.getFirst().category().equals("COMPILE_ERROR")));
            var tag = new Tag(f.category(),f.subtype(),first,"LLM",new Location(f.startLine(),f.endLine()),
                    f.reason(),f.suggestion(),List.of(f.excerpt()),List.of(),f.confidence(),
                    f.potential() ? "POTENTIAL" : "PREDICTED");
            if (first) tags.addFirst(tag);
            else tags.add(tag);
            primary |= first;
        }
        if (!primary) tags.addFirst(new Tag("NO_ERROR","NONE",true,"LLM",null,"模型未指出明确错误",
                "自行补充边界输入验证",List.of(),List.of(),null,"PREDICTED"));
        return tags;
    }
}
