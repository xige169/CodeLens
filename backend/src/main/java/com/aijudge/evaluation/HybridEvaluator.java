package com.aijudge.evaluation;

import com.aijudge.judge.Fixtures;
import com.aijudge.judge.JudgeExecutor.*;
import com.aijudge.llm.*;
import com.aijudge.llm.LlmClient.*;
import java.util.*;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;
import static com.aijudge.evaluation.Diagnosis.check;

public class HybridEvaluator {
    // Neither the teaching mapper nor the experiment writer should ever receive raw bodies.
    public record Call(String model, String requestSha256, String responseSha256, long elapsedMs, String status) {
        public Call {
            if (!requestSha256.matches("[0-9a-f]{64}") ||
                    responseSha256 != null && !responseSha256.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Expected SHA-256 fingerprints");
        }

        static Call capture(String model, String request, String response, long elapsedMs, String status) {
            return new Call(model,Fixtures.hash(request),response==null ? null : Fixtures.hash(response),elapsedMs,status);
        }
    }
    public record Outcome(Scoring.Scores scores, Review review, List<Diagnosis.Tag> tags, Call call) {}
    private final Standards standards;
    private final Diagnosis diagnosis;
    private final LlmClient client;
    private final JsonMapper json;
    private final ChatProtocol protocol;

    HybridEvaluator(Standards standards, Diagnosis diagnosis, LlmClient client, ChatProtocol protocol, JsonMapper json) {
        this.standards=standards;
        this.diagnosis=diagnosis;
        this.json=json;
        this.client=client;
        this.protocol=protocol;
    }

    public Outcome evaluate(Snapshot snapshot, String code, Result result) {
        boolean ce = result.verdict().equals("CE");
        var evidence = new ArrayList<Map<String,Object>>();
        for (int i=0;i<result.cases().size();i++) {
            var c = snapshot.cases().get(i);
            var t = result.cases().get(i);
            var row = new LinkedHashMap<String,Object>();
            row.put("caseId",t.caseId());
            row.put("kind",c.kind());
            row.put("feature",c.feature());
            row.put("verdict",t.verdict());
            if (c.visible()) {
                row.put("input",c.inputData());
                row.put("expected",c.expectedOutput());
                String out=t.actualOutput();
                row.put("actual",out==null ? null : out.substring(0,Math.min(out.length(),1024)));
            }
            evidence.add(row);
        }
        var payload = Map.of("problem",snapshot.problem().view(),"reference",snapshot.problem().referenceCode(),
                "source",code,"compileLog",result.compileLog(),"verdict",result.verdict(),"cases",evidence,
                "summary",result.summary(),"standards",standards.rubric(),"categories",standards.categories());
        String body = protocol.request(json,List.of(
                Map.of("role","system","content",standards.prompt),
                Map.of("role","user","content",json.writeValueAsString(payload))));
        long start = System.nanoTime();
        String raw = null, status = "CALL_FAILED";
        Review review = null;
        List<Diagnosis.Tag> tags;
        Integer logic = null, quality = null;
        try {
            Response response = client.complete(new Request(snapshot,code,result,body));
            raw = response.body();
            if (response.status()!=200) {
                status="HTTP_"+response.status();
                throw new IllegalArgumentException();
            }
            status="INVALID_RESPONSE";
            String content = ChatProtocol.content(json,raw);
            Review candidate = json.readerFor(Review.class).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(content);
            validateReview(candidate, ce);
            check(candidate.issues()!=null && candidate.issues().size()<=40);
            if (ce) check(candidate.issues().stream().anyMatch(i -> "COMPILE_ERROR".equals(i.category())));
            tags = diagnosis.classify(code,result,candidate.issues());
            if (!ce) {
                logic=sum(candidate,"logic");
                quality=sum(candidate,"quality");
            }
            review=candidate;
            status="OK";
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            tags=result.verdict().equals("AC") ? List.of() : diagnosis.classify(code,result,List.of());
        }
        return new Outcome(Scoring.score(result.summary(),ce,logic,quality),review,tags,
                Call.capture(protocol.model(),body,raw,(System.nanoTime()-start)/1_000_000,status));
    }

    private static boolean validFeedbackItems(List<String> items) {
        return items != null && items.stream().allMatch(item -> item != null && !item.isBlank());
    }

    static void validateReview(Review candidate, boolean ce) {
        Feedback feedback = candidate.feedback();
        check(feedback != null && feedback.summary() != null && !feedback.summary().isBlank() &&
                validFeedbackItems(feedback.strengths()) && validFeedbackItems(feedback.improvements()));
        check(ce ? candidate.marks().isEmpty() : candidate.marks().keySet().equals(Standards.METRICS.keySet()));
        candidate.marks().forEach((k,m) -> check(m.points()!=null && m.points()>=0 &&
                m.points()<=Standards.METRICS.get(k).max() && !m.basis().isBlank() && m.basis().length()<=1000));
    }

    static int sum(Review review, String name) {
        return review.marks().entrySet().stream().filter(e -> Standards.METRICS.get(e.getKey()).dimension().equals(name))
                .mapToInt(e -> e.getValue().points()).sum();
    }
}
