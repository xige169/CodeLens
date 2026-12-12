package com.aijudge;

import java.net.*;
import java.net.http.*;
import java.util.*;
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
    void cannotRegisterTeachersOrInspectPrivateCases() throws Exception {
        var student = new Browser().login(false);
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
        assertThat(options.path("examples").size()).isEqualTo(2);
        for (var example : options.path("examples")) {
            assertThat(example.size()).isEqualTo(2);
            assertThat(example.path("kind").asString()).isIn("LOGIC","BOUNDARY");
            assertThat(example.path("sourceCode").asString()).isNotBlank().isNotEqualTo(reference);
        }
        assertThat(student.get("/problems?status=DRAFT").path("total").asInt()).isZero();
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
        var submitted=student.call(202,"POST","/submissions",Map.of("problemId",pid,"sourceCode","int main(){}"));
        var eval=awaitResult(student,submitted.path("evaluationId").asLong());
        assertThat(eval.path("status").asString()).isEqualTo("FAILED");
        assertThat(eval.path("primaryError").isNull()).isTrue();
        assertThat(eval.path("failure").asString()).contains("模拟数据");
        teacher.call(200,"PUT",path+"/reference",Map.of("referenceCode","new_reference"));
        teacher.call(200,"PUT",path+"/test-cases",List.of(normal,normal,Map.of(
                "kind","BOUNDARY","visible",false,"inputData","9","expectedOutput","9")));
        String sub="/submissions/"+submitted.path("submissionId").asLong();
        assertThat(student.get(sub).toString()).doesNotContain("private_reference","secret_123","new_reference");
        assertThat(teacher.get(sub).toString()).contains("private_reference","secret_123").doesNotContain("new_reference");
        assertThat(teacher.get(path+"/submissions").path("total").asLong()).isEqualTo(1);
        assertThat(teacher.get(path+"/evaluations").path("total").asLong()).isEqualTo(1);
        teacher.call(200,"PATCH",path+"/status",Map.of("status","OFFLINE"));
        student.call(404,"GET",path,null);
    }

    @Test
    void publishesOpenApiDocument() throws Exception {
        var response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:"+port+"/v3/api-docs")).GET().build(),HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        var paths=json.readTree(response.body()).path("paths");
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
