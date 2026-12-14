package com.aijudge.evaluation;

import com.aijudge.evaluation.ExperimentWorker.*;
import com.aijudge.judge.Fixtures;
import com.aijudge.judge.JudgeExecutor.Trial;
import com.aijudge.llm.ChatProtocol;
import com.aijudge.llm.LlmClient.*;
import com.aijudge.problem.Problem;
import com.aijudge.testcase.TestCase;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class ExperimentWorkerTest {
    private final JsonMapper json = JsonMapper.builder().build();
    private final Problem.Input problem = new Problem.Input("Title","description","EASY","in","out",2000,256);
    private final String code = "int main(){return 0;}";
    private final Feedback feedback = new Feedback("ok", List.of(), List.of("test"));
    private final AtomicReference<String> request = new AtomicReference<>();
    private final Map<String,Object> prediction = new HashMap<>();
    private final SourceEvaluator source;

    ExperimentWorkerTest() throws IOException {
        var marks = new HashMap<String, Mark>();
        Standards.METRICS.keySet().forEach(k -> marks.put(k,new Mark(0,"zero")));
        prediction.put("correctness",0);
        prediction.put("boundary",0);
        prediction.put("feedback",feedback);
        prediction.put("issues",List.of());
        prediction.put("marks",marks);
        source = new SourceEvaluator(new Standards(json),json,body -> {
            request.set(body);
            return new Response(200,json.writeValueAsString(Map.of("choices",List.of(
                    Map.of("message",Map.of("content",json.writeValueAsString(prediction)))))));
        },new ChatProtocol("local",false));
    }

    @Test
    void blindPayloadIsAnAllowListAndZeroIsAValidScore() {
        var result = source.evaluate(problem,"teacher reference",code);
        var payload = json.readTree(json.readTree(request.get()).path("messages").get(1).path("content").asString());
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("problem","reference","source","standards","categories");
        assertThat(payload.path("problem").propertyNames()).containsExactlyInAnyOrder("title","description","difficulty",
                "inputSpec","outputSpec","timeLimitMs","memoryMb");
        assertThat(result.call().status()).isEqualTo("OK");
        assertThat(result.call().requestSha256()).isEqualTo(Fixtures.hash(request.get()));
        assertThat(result.call().toString()).doesNotContain("teacher reference",code);
        assertThat(result.scores().total()).isZero();
        assertThat(result.tags().getFirst().category()).isEqualTo("NO_ERROR");
    }

    @Test
    void failedCallsNeverRetainBodiesAndAnAbsentResponseDiffersFromAnEmptyResponse() throws Exception {
        var protocol = new ChatProtocol("local",false);
        for (String body : List.of("", "网关错误，包含敏感信息")) {
            var evaluator = new SourceEvaluator(new Standards(json),json,
                    payload -> new Response(503,body),protocol);
            var call = evaluator.evaluate(problem,"reference",code).call();
            assertThat(call.status()).isEqualTo("HTTP_503");
            assertThat(call.responseSha256()).isEqualTo(Fixtures.hash(body));
        }
        var unavailable = new SourceEvaluator(new Standards(json),json,
                payload -> { throw new IOException("offline"); },protocol);
        var call = unavailable.evaluate(problem,"reference",code).call();
        assertThat(call.status()).isEqualTo("CALL_FAILED");
        assertThat(call.responseSha256()).isNull();
        assertThatThrownBy(() -> new HybridEvaluator.Call("local","raw request",null,1,"OK"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void blindValidationRejectsInvalidScoresAndInventedEvidence() {
        for (Object invalid : List.of(-1,51,0.001)) {
            prediction.put("correctness",invalid);
            assertThat(source.evaluate(problem,"ref",code).call().status()).isEqualTo("INVALID_RESPONSE");
        }
        prediction.put("correctness",50);
        prediction.put("issues",List.of(new SourceEvaluator.Finding("LOGIC_ERROR","CONDITION_ERROR",
                1,1,"missing","reason","fix",0.7,false)));
        var bad = source.evaluate(problem,"ref",code);
        assertThat(bad.review()).isNull();
        assertThat(bad.tags()).isEmpty();
        assertThat(bad.scores().total()).isNull();
    }

    @Test
    void blindRejectsNullFeedbackItemsButAcceptsEmptyLists() {
        prediction.put("feedback",new Feedback("ok",Collections.singletonList(null),List.of()));
        var bad = source.evaluate(problem,"ref",code);
        assertThat(bad.call().status()).isEqualTo("INVALID_RESPONSE");
        assertThat(bad.review()).isNull();
        assertThat(bad.scores().total()).isNull();

        prediction.put("feedback",new Feedback("ok",List.of(),List.of()));
        assertThat(source.evaluate(problem,"ref",code).call().status()).isEqualTo("OK");
    }

    @Test
    void blindPredictedCeKeepsFeedbackAndNoMarks() {
        prediction.put("issues",List.of(new SourceEvaluator.Finding("COMPILE_ERROR","SYNTAX_ERROR",
                1,1,"return","reason","fix",0.8,false)));
        assertThat(source.evaluate(problem,"ref",code).call().status()).isEqualTo("INVALID_RESPONSE");
        prediction.put("marks",Map.of());
        prediction.put("correctness",null);
        prediction.put("boundary",null);
        var result = source.evaluate(problem,"ref",code);
        assertThat(result.tags().getFirst().verificationStatus()).isEqualTo("PREDICTED");
        assertThat(result.scores().total()).isNull();
        assertThat(result.review().feedback()).isEqualTo(feedback);
    }

    private Job job(Strategy strategy) {
        return new Job("id","hash",1,1,1,strategy,problem,"ref",code,
                List.of(new TestCase(1,1,"x","1","NORMAL",true,"normal"),
                        new TestCase(2,1,"hidden","2","BOUNDARY",false,"edge")),
                new Evidence(false,"",List.of(new Trial(1,"AC","1",null,null),new Trial(2,"WA","0",null,null))));
    }

    @Test
    void traditionalUsesOnlyRulePointsAndBlindRejectsEvidence() throws Exception {
        var worker = new ExperimentWorker(Mode.REHEARSAL);
        var rules = worker.evaluate(job(Strategy.TRADITIONAL));
        assertThat(rules.callStatus()).isEqualTo("NOT_USED");
        assertThat(rules.simulated()).isFalse();
        assertThat(rules.scores().correctness()).isEqualByComparingTo("50");
        assertThat(rules.scores().boundary()).isZero();
        assertThat(rules.scores().total()).isNull();
        assertThat(rules.tags().getFirst().category()).isEqualTo("UNKNOWN_ERROR");
        assertThatThrownBy(() -> worker.evaluate(job(Strategy.LLM_ONLY))).isInstanceOf(IllegalArgumentException.class);
        var hybrid = worker.evaluate(job(Strategy.RULE_LLM));
        assertThat(hybrid.simulated()).isTrue();
        assertThat(hybrid.scores().correctness()).isEqualTo(rules.scores().correctness());
        assertThat(hybrid.callStatus()).isEqualTo("OK");
    }
}
