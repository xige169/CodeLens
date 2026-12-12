package com.aijudge.evaluation;

import com.aijudge.config.Settings;
import com.aijudge.judge.JudgeExecutor.*;
import com.aijudge.llm.*;
import com.aijudge.llm.LlmClient.*;
import com.aijudge.problem.Problem;
import com.aijudge.testcase.TestCase;
import com.aijudge.user.User;
import com.aijudge.submission.Records.Entry;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class ModelTest {
    @Test
    void chatEndpointValidatesEvidenceScoresAndRestrictsFeedback() throws Exception {
        var json=JsonMapper.builder().build();
        var standards=new Standards(json);
        var snapshot=new Snapshot(new Problem(1,1,"title","description","EASY","input","output","secret-reference",
                2000,256,"PUBLISHED",1,null),List.of(new TestCase(1,1,"secret-input","secret-output","NORMAL",false,"普通")));
        var run=new Result("WA","","docker",new Scoring.Summary(0,1,1,1),List.of(new Trial(1,"WA","secret-actual",1L,1L)));
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var request=new AtomicReference<String>();
        var body=new AtomicReference<String>();
        server.createContext("/v1/chat/completions",x -> {
            request.set(new String(x.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            byte[] response=json.writeValueAsBytes(Map.of("choices",List.of(Map.of("message",Map.of("content",body.get())))));
            x.sendResponseHeaders(200,response.length);
            try (var out=x.getResponseBody()) { out.write(response); }
        });
        server.start();
        var config=new Settings(null,null,false,Settings.JudgeMode.DOCKER,Settings.LlmMode.ONLINE,"test-model",
                "http://127.0.0.1:"+server.getAddress().getPort()+"/v1","local-key","test");
        var evaluator=new HybridEvaluator(config,standards,new Diagnosis(standards),null,new OpenAiCompatibleClient(config),json);
        var feedback=new Feedback("secret-reference",List.of("secret-reference"),List.of("secret-reference"));
        var marks=new HashMap<String,Mark>();
        Standards.METRICS.forEach((k,v) -> marks.put(k,new Mark(v.max(),"secret-reference")));
        var issue=new Issue("LOGIC_ERROR","CALCULATION_ERROR",1,1,"return",List.of(1L),
                "secret-reference","secret-reference",0.9);
        var review=new Review(marks,List.of(issue),feedback);
        try {
            body.set(json.writeValueAsString(review));
            var result=evaluator.evaluate(snapshot,"return 0;",run);
            assertThat(result.call().status()).isEqualTo("OK");
            assertThat(request.get()).contains("secret-reference").doesNotContain("secret-input","secret-output","secret-actual","local-key");
            assertThat(result.scores().total()).isEqualByComparingTo("50");
            var student=new User(1,"test",null,"STUDENT",true);
            var entry=new Entry(1,1,1,1,1L,"RULE_LLM","COMPLETED","DOCKER","ONLINE",true,
                    result.scores().total(),true,"1","1",null,null,null,"AC");
            var report=new StudentReport(standards,json);
            var tags=report.tags(student,entry,result.tags());
            assertThat(tags.toString()).doesNotContain("secret-reference");
            assertThat(report.feedback(student,entry,tags,feedback).toString()).doesNotContain("secret-reference");
            marks.put("algorithm",new Mark(9,"invalid"));
            body.set(json.writeValueAsString(review));
            var invalid=evaluator.evaluate(snapshot,"return 0;",run);
            assertThat(invalid.call().status()).isEqualTo("INVALID_RESPONSE");
            assertThat(invalid.scores().total()).isNull();
            assertThat(invalid.scores().boundary()).isEqualByComparingTo("20");
            body.set("malformed");
            assertThat(evaluator.evaluate(snapshot,"return 0;",run).review()).isNull();
        } finally {
            server.stop(0);
        }
        var failed=evaluator.evaluate(snapshot,"return 0;",run);
        assertThat(failed.call().status()).isEqualTo("CALL_FAILED");
        assertThat(failed.scores().total()).isNull();
    }
}
