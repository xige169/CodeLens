package com.aijudge;

import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import com.aijudge.submission.Records;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ApiTest {
    @LocalServerPort int port;
    @Autowired Records records;
    @Autowired org.springframework.jdbc.core.JdbcTemplate db;

    private void assertAudit(long id, String model, String status) {
        var row=db.queryForMap("SELECT * FROM llm_call_log WHERE evaluation_id=?",id);
        assertThat(row.get("model_name")).isEqualTo(model);
        assertThat(row.get("prompt_version")).isEqualTo(com.aijudge.evaluation.Standards.PROMPT);
        assertThat(row.get("status")).isEqualTo(status);
        assertThat((Long)row.get("elapsed_ms")).isNotNegative();
        assertThat((String)row.get("request_body")).matches("sha256:[0-9a-f]{64}");
        assertThat((String)row.get("response_body")).matches("sha256:[0-9a-f]{64}");
    }

    static final JsonMapper json = JsonMapper.builder().build();

    class Browser {
        final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
        String token;

        JsonNode call(int status, String method, String path, Object data) throws Exception {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path));
            if (!method.equals("GET")) {
                if (token == null) token = get("/auth/csrf").path("token").asString();
                request.header("X-CSRF-TOKEN", token);
            }
            request.header("Content-Type", "application/json").method(method, data == null
                    ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data)));
            var result = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            assertThat(result.statusCode()).as(method + " " + path + ": " + result.body()).isEqualTo(status);
            if (path.equals("/auth/login") || path.equals("/auth/logout")) token = null;
            return result.body().isEmpty() ? json.nullNode() : json.readTree(result.body());
        }

        JsonNode get(String path) throws Exception {
            return call(200, "GET", path, null);
        }

        Browser login(boolean teacher) throws Exception {
            String username = teacher ? "teacher" : "s" + UUID.randomUUID();
            var credentials = Map.of("username",username,"password","teacher-test-pw");
            if (!teacher) call(201,"POST","/auth/register",credentials);
            call(200,"POST","/auth/login",credentials);
            return this;
        }
    }

    @Test
    void teacherConfiguresModelWithoutExposingCredentials() throws Exception {
        String path="/model-settings";
        var teacher=new Browser().login(true);
        var student=new Browser().login(false);
        var server=com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        String base="http://127.0.0.1:"+server.getAddress().getPort()+"/v1";
        String secret="test-private-"+UUID.randomUUID();
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        var evaluating=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        server.createContext("/v1/chat/completions", exchange -> {
            var body=json.readTree(exchange.getRequestBody().readAllBytes());
            boolean valid=("Bearer "+secret).equals(exchange.getRequestHeaders().getFirst("Authorization"))
                    && "test-chat".equals(body.path("model").asString());
            // Hold the first evaluation (after two configuration checks) inside the local stub.
            if (valid && calls.incrementAndGet()==3) {
                evaluating.countDown();
                try { release.await(10,TimeUnit.SECONDS); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            }
            var bytes=json.writeValueAsBytes(Map.of("choices",List.of(Map.of(
                    "finish_reason","stop","message",Map.of("content","{\"ok\":true}")))));
            exchange.sendResponseHeaders(valid ? 200 : 401,bytes.length);
            try (var out=exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        try {
            new Browser().call(401,"GET",path,null);
            long rev=teacher.get(path).path("revision").asLong();
            var change=new HashMap<String,Object>(Map.of("mode","ONLINE","revision",rev,"model","test-chat",
                    "baseUrl",base,"apiKey",secret));
            student.call(403,"GET",path,null);
            student.call(403,"PUT",path,change);
            student.call(403,"POST",path+"/test",change);
            change.put("baseUrl","http://example.org/v1");
            teacher.call(400,"PUT",path,change);
            change.put("baseUrl",base);
            teacher.call(204,"POST",path+"/test",change);
            assertThat(teacher.get(path).path("mode").asString()).isEqualTo("MOCK");
            var saved=teacher.call(200,"PUT",path,change);
            assertThat(saved.toString()).doesNotContain(secret,"apiKey","encrypted");
            assertThat(teacher.get(path)).isEqualTo(saved);
            assertThat(saved.path("hasKey").asBoolean()).isTrue();
            String reveal=path+"/reveal?revision="+(rev+1);
            student.call(403,"POST",reveal,null);
            new Browser().call(401,"POST",reveal,null);
            teacher.call(409,"POST",path+"/reveal?revision="+rev,null);
            assertThat(teacher.call(200,"POST",reveal,null).path("apiKey").asString()).isEqualTo(secret);
            teacher.call(409,"PUT",path,change);
            change.put("revision",rev+1);
            change.put("apiKey","");
            change.put("baseUrl",base+"/other");
            teacher.call(400,"POST",path+"/test",change);
            teacher.call(400,"PUT",path,change);
            change.put("baseUrl",base);
            teacher.call(204,"POST",path+"/test",change);
            long pid=student.get("/problems").at("/items/0/id").asLong();
            var opts=student.get("/problems/"+pid+"/submission-options");
            assertThat(opts.path("llmMode").asString()).isEqualTo("ONLINE");
            var submission=new HashMap<String,Object>(Map.of("problemId",pid,"sourceCode",opts.at("/examples/0/sourceCode").asString()));
            student.call(409,"POST","/submissions",submission);
            submission.put("allowOnline",true);
            var ticket=student.call(202,"POST","/submissions",submission);
            long id=ticket.path("evaluationId").asLong();
            String repeats="/submissions/"+ticket.path("submissionId").asLong()+"/evaluations";
            try {
                assertThat(evaluating.await(10,TimeUnit.SECONDS)).isTrue();
                teacher.call(409,"POST",repeats,null);
                assertThat(teacher.get(repeats).path("total").asLong()).isOne();
            } finally {
                release.countDown();
            }
            assertThat(awaitResult(student,id).path("status").asString()).isEqualTo("PARTIAL");
            long repeat=teacher.call(202,"POST",repeats,null).path("evaluationId").asLong();
            assertThat(awaitResult(student,repeat).path("status").asString()).isEqualTo("PARTIAL");
            assertThat(calls.get()).isEqualTo(4);
            assertAudit(id,"test-chat","INVALID_RESPONSE");
            assertAudit(repeat,"test-chat","INVALID_RESPONSE");
        } finally {
            server.stop(0);
            var reset=teacher.call(200,"PUT",path,Map.of("revision",teacher.get(path).path("revision").asLong(),"mode","MOCK"));
            assertThat(reset.path("hasKey").asBoolean()).isFalse();
        }
    }

    @Test
    void cannotRegisterTeachersOrInspectPrivateCases() throws Exception {
        var student = new Browser().login(false);
        for (String path : java.util.List.of("/evaluation-standards","/error-categories")) {
            assertThat(student.get(path+"?version=1.0")).isEqualTo(student.get(path));
            student.call(404,"GET",path+"?version=missing",null);
        }
        assertThat(student.get("/auth/me").path("role").asString()).isEqualTo("STUDENT");
        student.call(403,"GET","/problems/1/test-cases",null);
        student.call(403,"GET","/problems/1/reference",null);
        student.call(204,"POST","/auth/logout",null);
        student.call(401,"GET","/auth/me",null);
    }

    JsonNode awaitResult(Browser user, long id) throws Exception {
        for (int i=0; i<100; i++) {
            var status = user.get("/evaluations/"+id+"/status").path("status").asString();
            if (Set.of("COMPLETED","FAILED","PARTIAL").contains(status))
                return user.get("/evaluations/"+id);
            Thread.sleep(100);
        }
        throw new AssertionError("评测等待超时");
    }

    @Test
    void practiceExamplesContainOnlyBrokenSourceForPublishedMockProblems() throws Exception {
        var student = new Browser().login(false);
        var teacher = new Browser().login(true);
        var problems = student.get("/problems?title=" + URLEncoder.encode("求和",java.nio.charset.StandardCharsets.UTF_8));
        assertThat(problems.path("total").asInt()).isEqualTo(1);
        var path = "/problems/" + problems.at("/items/0/id").asLong();
        var reference = teacher.get(path + "/reference").path("referenceCode").asString();
        var options = student.get(path + "/submission-options");
        assertThat(options.path("judgeMode").asString()).isEqualTo("MOCK");
        var kinds = new HashSet<String>();
        for (var example : options.path("examples")) {
            assertThat(example.size()).isEqualTo(2);
            kinds.add(example.path("kind").asString());
            assertThat(example.path("sourceCode").asString()).isNotBlank().isNotEqualTo(reference);
        }
        assertThat(kinds).containsExactlyInAnyOrder("LOGIC","BOUNDARY","CE");
        assertThat(student.get("/problems?status=DRAFT").path("total").asInt()).isZero();
    }

    @Test
    void integrationResultIsScopedToOneRoundAndNeverContainsPrivateFields() throws Exception {
        var student = new Browser().login(false);
        var teacher = new Browser().login(true);
        var problem = student.get("/problems").at("/items/0");
        long pid = problem.path("id").asLong();
        int revision = problem.path("revision").asInt();
        var examples = student.get("/problems/"+pid+"/submission-options").path("examples");
        for (var example : examples) {
            var submitted = student.call(202,"POST","/submissions",Map.of("problemId",pid,"revision",revision,
                    "sourceCode",example.path("sourceCode").asString()));
            long id = submitted.path("evaluationId").asLong();
            var report = awaitResult(student,id);
            assertAudit(id,"mock-v1","OK");
            String path = "/integrations/evaluations/"+id;
            var summary = student.get(path);
            assertThat(summary.propertyNames()).containsExactlyInAnyOrder("schemaVersion","evaluationId",
                    "submissionId","problemId","revision","status","verdict","scoreValid","totalScore",
                    "scores","diagnosticValid","primaryError","judgeMode","llmMode","simulated",
                    "ruleVersion","promptVersion","reportPath");
            assertThat(summary.path("schemaVersion").asString()).isEqualTo("1.0");
            assertThat(summary.path("problemId").asLong()).isEqualTo(pid);
            assertThat(summary.path("revision").asInt()).isEqualTo(revision);
            assertThat(summary.path("reportPath").asString()).isEqualTo("/#/evaluations/"+id);
            assertThat(summary.path("simulated").asBoolean()).isTrue();
            assertThat(summary.path("scores").propertyNames())
                    .containsExactlyInAnyOrder("correctness","boundary","logic","quality");
            assertThat(summary.path("primaryError").propertyNames()).containsExactlyInAnyOrder("category","subtype");
            for (String field : List.of("evaluationId","submissionId","status","verdict","scoreValid","totalScore",
                    "scores","diagnosticValid","judgeMode","llmMode","ruleVersion","promptVersion"))
                assertThat(summary.get(field)).as(field).isEqualTo(report.get(field));
            for (String field : List.of("category","subtype"))
                assertThat(summary.at("/primaryError/"+field)).isEqualTo(report.at("/primaryError/"+field));
            assertThat(teacher.get(path)).isEqualTo(summary);
            if (example.path("kind").asString().equals("BOUNDARY")) {
                new Browser().call(401,"GET",path,null);
                new Browser().login(false).call(404,"GET",path,null);
                var repeat = teacher.call(202,"POST","/submissions/"+submitted.path("submissionId").asLong()+"/evaluations",null);
                long next = repeat.path("evaluationId").asLong();
                awaitResult(student,next);
                // Late callbacks and lost commit acknowledgements must not change a report.
                records.running(id);
                records.finish(id,"FAILED",null,false,"late failure");
                assertThat(student.get(path)).isEqualTo(summary);
                assertThat(student.get("/integrations/evaluations/"+next).path("evaluationId").asLong()).isEqualTo(next);
            }
        }
    }

    private JsonNode exercise(Browser student, long id) throws Exception {
        for (var item : student.get("/practice")) if (item.path("id").asLong()==id) return item;
        throw new AssertionError("missing published problem");
    }

    @org.springframework.beans.factory.annotation.Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void practiceIsPersonalAndRanksValidScoresIndependentlyOfPasses() throws Exception {
        var student=new Browser().login(false);
        var other=new Browser().login(false);
        var teacher=new Browser().login(true);
        var problem=student.get("/problems").at("/items/0");
        long pid=problem.path("id").asLong();
        String bookmark="/practice/"+pid+"/bookmark";
        new Browser().call(401,"GET","/practice",null);
        teacher.call(403,"GET","/practice",null);
        teacher.call(403,"PUT",bookmark,null);
        student.call(204,"PUT",bookmark,null);
        student.call(204,"PUT",bookmark,null);
        var initial=exercise(student,pid);
        assertThat(initial.path("bookmarked").asBoolean()).isTrue();
        assertThat(initial.path("bestScore").isNull()).isTrue();
        assertThat(initial.path("passed").asBoolean()).isFalse();
        assertThat(initial.toString()).doesNotContain("sourceCode","referenceCode","testCases");
        assertThat(exercise(other,pid).path("bookmarked").asBoolean()).isFalse();

        // Real and simulated rounds in the isolated test database, without calling a remote model.
        var fixture=new com.aijudge.judge.Fixtures(json).tasks().stream()
                .filter(t -> t.title().equals(problem.path("title").asString())).findFirst().orElseThrow();
        for (String kind : List.of("AC","BOUNDARY","CE")) {
            String source=fixture.examples().stream().filter(x -> x.kind().equals(kind)).findFirst().orElseThrow().source();
            var ticket=student.call(202,"POST","/submissions",Map.of("problemId",pid,"sourceCode",source));
            long eid=ticket.path("evaluationId").asLong();
            awaitResult(student,eid);
            if (kind.equals("AC")) {
                var mock=exercise(student,pid);
                assertThat(mock.path("simulatedPass").asBoolean()).isTrue();
                assertThat(mock.path("simulatedScore").asBoolean()).isTrue();
                assertThat(mock.path("passed").asBoolean()).isFalse();
                jdbc.update("UPDATE evaluation SET judge_mode='DOCKER',llm_mode='ONLINE',total_score=0 WHERE id=?",eid);
                var zero=exercise(student,pid);
                assertThat(zero.path("bestScore").isNumber()).isTrue();
                assertThat(zero.path("bestScore").asInt()).isZero();
                assertThat(zero.path("passed").asBoolean()).isTrue();
                var repeat=teacher.call(202,"POST","/submissions/"+ticket.path("submissionId").asLong()+"/evaluations",null);
                long next=repeat.path("evaluationId").asLong();
                awaitResult(student,next);
                assertThat(exercise(student,pid).path("attempts").asInt()).isOne();
                jdbc.update("UPDATE evaluation SET llm_mode='ONLINE',total_score=95 WHERE id=?",next);
                assertThat(exercise(student,pid).path("bestEvaluationId").asLong()).isEqualTo(next);
            }
        }
        var result=exercise(student,pid);
        assertThat(result.path("attempts").asInt()).isEqualTo(3);
        assertThat(result.path("passed").asBoolean()).isTrue();
        assertThat(result.path("lastVerdict").asString()).isEqualTo("CE");
        assertThat(result.path("bestScore").asInt()).isEqualTo(95);
        assertThat(exercise(other,pid).path("attempts").asInt()).isZero();
        student.call(204,"DELETE",bookmark,null);
        assertThat(exercise(student,pid).path("bookmarked").asBoolean()).isFalse();
    }

    @Test
    void allDemoSubmissionsProduceStableEvidence() throws Exception {
        var student = new Browser().login(false);
        var teacher = new Browser().login(true);
        var other = new Browser().login(false);
        var data = new com.aijudge.judge.Fixtures(json);
        int count = 0;
        for (var task : data.tasks()) {
            var problems = student.get("/problems").path("items");
            long problem = 0;
            for (var p : problems) if (task.title().equals(p.path("title").asString())) problem=p.path("id").asLong();
            assertThat(problem).isPositive();
            for (var sample : task.examples()) {
                var created = student.call(202,"POST","/submissions",Map.of("problemId",problem,"sourceCode",sample.source()));
                long id = created.path("evaluationId").asLong();
                var result=awaitResult(student,id);
                assertThat(result.path("status").asString()).as(result.toString()).isEqualTo("COMPLETED");
                assertThat(result.path("scoreValid").asBoolean()).isEqualTo(!sample.kind().equals("CE"));
                assertThat(result.path("primaryError").path("subtype").asString()).isEqualTo(sample.subtype());
                if (sample.kind().equals("CE")) {
                    assertThat(result.path("totalScore").isNull()).isTrue();
                    assertThat(result.at("/scores/boundary").isNull()).isTrue();
                    assertThat(result.path("feedback").path("summary").asString()).isNotBlank();
                }
                if (count++==0) {
                    String sub="/submissions/"+created.path("submissionId").asLong();
                    var item=student.get("/submissions").at("/items/0");
                    String name=student.get("/auth/me").path("username").asString();
                    assertThat(item.path("studentName").asString()).isEqualTo(name);
                    assertThat(item.path("problemTitle").asString()).isEqualTo(task.title());
                    String filter="?studentName="+name+"&problemTitle="+URLEncoder.encode(task.title(),java.nio.charset.StandardCharsets.UTF_8);
                    assertThat(teacher.get("/evaluations"+filter).at("/items/0/studentName").asString()).isEqualTo(name);
                    assertThat(student.get("/submissions?problemTitle=absentXYZ").path("total").asInt()).isZero();
                    assertThat(item.path("judgeMode").asString()).isEqualTo("MOCK");
                    assertThat(item.path("totalScore").asInt()).isEqualTo(100);
                    assertThat(student.get("/evaluations").at("/items/0/verdict").asString()).isEqualTo("AC");
                    String path="/judge-results/"+result.path("judgeId").asLong()+"/cases";
                    assertThat(student.get(path).get(1).has("inputData")).isFalse();
                    assertThat(teacher.get(path).get(1).has("inputData")).isTrue();
                    other.call(404,"GET","/evaluations/"+id,null);
                    other.call(404,"GET",sub,null);
                    other.call(404,"GET",path,null);
                    var again=teacher.call(202,"POST",sub+"/evaluations",null);
                    var next=awaitResult(student,again.path("evaluationId").asLong());
                    assertThat(next.path("judgeId")).isEqualTo(result.path("judgeId"));
                    assertThat(student.get(sub+"/evaluations").path("total").asLong()).isEqualTo(2);
                }
            }
        }
        assertThat(count).isEqualTo(30);
        assertThat(student.get("/evaluations?scoreValid=false&errorCategory=COMPILE_ERROR").path("total").asLong()).isEqualTo(5);
        assertThat(student.get("/submissions").path("total").asLong()).isEqualTo(30);
        assertThat(other.get("/evaluations?studentId="+student.get("/auth/me").get("id")).path("total").asLong()).isZero();
    }

    @Test
    void teacherMaintainsVersionedCasesAndHiddenDataStaysPrivate() throws Exception {
        var teacher = new Browser().login(true);
        var student = new Browser().login(false);
        var body = Map.of("title","快照验证","description","输出读入的数字","difficulty","EASY",
                "inputSpec","一个整数","outputSpec","一个整数");
        student.call(403,"POST","/problems",body);
        var pid=teacher.call(201,"POST","/problems",body).path("id").asLong();
        String path="/problems/"+pid;
        student.call(404,"GET",path,null);
        student.call(404,"GET",path+"/submission-options",null);
        assertThat(teacher.get("/problems?status=DRAFT").path("total").asInt()).isPositive();
        teacher.call(200,"PUT",path+"/reference",Map.of("referenceCode","private_reference"));
        teacher.call(400,"PATCH",path+"/status",Map.of("status","PUBLISHED"));
        var normal=Map.of("kind","NORMAL","visible",true,"inputData","2","expectedOutput","2");
        var boundary=Map.of("kind","BOUNDARY","visible",false,"inputData","secret_123","expectedOutput","0","feature","零值");
        teacher.call(200,"PUT",path+"/test-cases",List.of(normal,boundary));
        var hidden=teacher.get(path+"/test-cases?kind=BOUNDARY&visible=false");
        assertThat(hidden.size()).isEqualTo(1);
        var testPath="/test-cases/"+hidden.get(0).path("id").asLong();
        assertThat(teacher.get(testPath).path("inputData").asString()).isEqualTo("secret_123");
        teacher.call(200,"PATCH",path+"/status",Map.of("status","PUBLISHED"));
        assertThat(student.get(path+"/submission-options").path("examples").size()).isZero();
        teacher.call(400,"DELETE",testPath,null);
        assertThat(student.get(path).toString()).doesNotContain("private_reference");
        assertThat(student.get(path+"/samples").size()).isEqualTo(1);
        int revision=student.get(path).path("revision").asInt();
        for (Number value : List.of(0,-1,revision+0.5))
            student.call(400,"POST","/submissions",Map.of("problemId",pid,"sourceCode","int main(){}","revision",value));
        student.call(409,"POST","/submissions",Map.of("problemId",pid,"sourceCode","int main(){}","revision",revision-1));
        assertThat(student.get("/submissions").path("total").asInt()).isZero();
        assertThat(student.get("/evaluations").path("total").asInt()).isZero();
        var submitted=student.call(202,"POST","/submissions",Map.of("problemId",pid,"sourceCode","int main(){}","revision",revision));
        var eval=awaitResult(student,submitted.path("evaluationId").asLong());
        assertThat(eval.path("status").asString()).isEqualTo("FAILED");
        assertThat(eval.path("primaryError").isNull()).isTrue();
        assertThat(eval.path("failure").asString()).contains("模拟数据");
        assertThat(exercise(student,pid).path("attempts").asInt()).isOne();
        assertThat(exercise(student,pid).path("bestScore").isNull()).isTrue();
        teacher.call(200,"PUT",path+"/reference",Map.of("referenceCode","new_reference"));
        assertThat(exercise(student,pid).path("attempts").asInt()).isZero();
        teacher.call(200,"PUT",path+"/test-cases",List.of(normal,normal,Map.of(
                "kind","BOUNDARY","visible",false,"inputData","9","expectedOutput","9")));
        String sub="/submissions/"+submitted.path("submissionId").asLong();
        assertThat(student.get(sub).toString()).doesNotContain("private_reference","secret_123","new_reference");
        assertThat(teacher.get(sub).toString()).contains("private_reference","secret_123").doesNotContain("new_reference");
        assertThat(teacher.get(path+"/submissions").path("total").asLong()).isEqualTo(1);
        assertThat(teacher.get(path+"/evaluations").path("total").asLong()).isEqualTo(1);
        teacher.call(200,"PATCH",path+"/status",Map.of("status","OFFLINE"));
        student.call(404,"GET",path,null);
        var summary=student.get("/integrations/evaluations/"+submitted.path("evaluationId").asLong());
        assertThat(summary.path("revision").asInt()).isEqualTo(revision);
        assertThat(summary.path("status").asString()).isEqualTo("FAILED");
        assertThat(summary.path("primaryError").isNull()).isTrue();
        assertThat(summary.path("totalScore").isNull()).isTrue();
        assertThat(summary.has("failure")).isFalse();
        for (var score : summary.path("scores")) assertThat(score.isNull()).isTrue();
    }

    @Test
    void publishesOpenApiDocument() throws Exception {
        var response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:"+port+"/v3/api-docs")).GET().build(),HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        var document=json.readTree(response.body());
        var paths=document.path("paths");
        var integration=paths.get("/api/v1/integrations/evaluations/{id}");
        assertThat(integration).isNotNull();
        assertThat(integration.path("get").path("responses").toString()).contains("IntegrationResult");
        var schemas=document.at("/components/schemas");
        assertThat(schemas.at("/IntegrationResult/properties/scores/$ref").asString()).endsWith("/ScoreBreakdown");
        assertThat(schemas.at("/IntegrationResult/properties/totalScore/type").toString()).contains("number","null");
        assertThat(schemas.at("/IntegrationResult/properties/verdict/type").toString()).contains("string","null");
        assertThat(schemas.at("/ErrorCode/type").toString()).contains("object","null");
        for (var score : schemas.at("/ScoreBreakdown/properties"))
            assertThat(score.get("type").toString()).contains("number","null");
        assertThat(document.at("/components/schemas/SubmissionInput/properties").has("revision")).isTrue();
        assertThat(paths.has("/api/v1/evaluations")).isTrue();
        assertThat(paths.has("/api/v1/problems/{id}/test-cases")).isTrue();
        assertThat(paths.has("/api/v1/auth/logout")).isTrue();
        assertThat(paths.get("/api/v1/submissions/{id}/evaluations").has("get")).isTrue();
        assertThat(paths.get("/api/v1/submissions/{id}/evaluations").has("post")).isTrue();
        assertThat(paths.get("/api/v1/auth/csrf").get("get").has("parameters")).isFalse();
        assertThat(paths.get("/api/v1/problems").get("post").toString()).contains("ProblemInput");
        assertThat(paths.get("/api/v1/submissions").get("post").toString()).contains("SubmissionInput");
        assertThat(paths.get("/api/v1/problems/{id}/test-cases").get("post").toString()).contains("TestCaseInput");
    }

    @Test
    void roleComesFromServerAndCsrfIsMandatory() throws Exception {
        var browser=new Browser();
        var data=Map.of("username","s"+UUID.randomUUID(),"password","test-password","role","TEACHER");
        browser.token="invalid";
        browser.call(403,"POST","/auth/register",data);
        browser.token=null;
        browser.call(201,"POST","/auth/register",data);
        var user=browser.call(200,"POST","/auth/login",data);
        assertThat(user.path("role").asString()).isEqualTo("STUDENT");
        assertThat(user.has("passwordHash")).isFalse();
        browser.call(403,"POST","/submissions/1/evaluations",null);
        browser.call(400,"GET","/evaluations?pageSize=1000",null);
    }
}
