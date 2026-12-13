package com.aijudge;

import com.aijudge.judge.Fixtures;
import com.aijudge.problem.ProblemMapper;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SubmissionCapacityTest {
    @LocalServerPort int port;
    @Autowired ThreadPoolTaskScheduler scheduler;
    @Autowired ProblemMapper problems;
    @Autowired Fixtures fixtures;

    @Test
    void concurrentAdmissionsAcrossProblemsAreBoundedAndRecoverAfterCompletion() throws Exception {
        var api = new ApiTest();
        api.port = port;
        var student = api.new Browser().login(false);
        var other = api.new Browser().login(false);
        var teacher = api.new Browser().login(true);
        var token = student.get("/auth/csrf").path("token").asString();
        var requests = new ArrayList<HttpRequest>();
        for (var task : fixtures.tasks()) {
            long pid = problems.fixture(task.code());
            var source = task.examples().getFirst().source();
            requests.add(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/v1/submissions"))
                    .header("Content-Type","application/json").header("X-CSRF-TOKEN",token)
                    .POST(HttpRequest.BodyPublishers.ofString(ApiTest.json.writeValueAsString(
                            Map.of("problemId",pid,"sourceCode",source)))).build());
        }
        // Hold the real single worker while testing admission, not timing against a fast Mock Judge.
        var stopped = new CountDownLatch(1);
        var ids = new ArrayList<Long>();
        long firstSubmission = 0;
        var task = fixtures.tasks().getFirst();
        var sample = Map.of("problemId",problems.fixture(task.code()),"sourceCode",task.examples().getFirst().source());
        scheduler.stop(stopped::countDown);
        try {
            assertThat(stopped.await(5,TimeUnit.SECONDS)).isTrue();
            var responses = requests.stream().map(req -> student.client.sendAsync(
                    req,HttpResponse.BodyHandlers.ofString())).toList();
            for (var response : responses) {
                var reply = response.get(10,TimeUnit.SECONDS);
                var json = ApiTest.json.readTree(reply.body());
                if (reply.statusCode() == 202) {
                    ids.add(json.path("evaluationId").asLong());
                    firstSubmission = json.path("submissionId").asLong();
                } else {
                    assertThat(reply.statusCode()).isEqualTo(429);
                    assertThat(json.path("detail").asString()).contains("本次未提交");
                }
            }
            assertThat(ids).hasSize(3).doesNotHaveDuplicates();
            assertThat(student.get("/submissions").path("total").asInt()).isEqualTo(3);
            assertThat(student.get("/evaluations").path("total").asInt()).isEqualTo(3);
            ids.add(other.call(202,"POST","/submissions",sample).path("evaluationId").asLong());
        } finally {
            scheduler.start();
        }
        for (long id : ids.subList(0,3)) api.awaitResult(student,id);
        api.awaitResult(other,ids.getLast());

        // A teacher repeat must neither consume a student slot nor bypass the duplicate guard.
        var ticket = "/submissions/"+firstSubmission+"/evaluations";
        stopped = new CountDownLatch(1);
        scheduler.stop(stopped::countDown);
        ids.clear();
        try {
            assertThat(stopped.await(5,TimeUnit.SECONDS)).isTrue();
            ids.add(teacher.call(202,"POST",ticket,null).path("evaluationId").asLong());
            teacher.call(409,"POST",ticket,null);
            for (int i = 0; i < 3; i++)
                ids.add(student.call(202,"POST","/submissions",sample).path("evaluationId").asLong());
            student.call(429,"POST","/submissions",sample);
        } finally {
            scheduler.start();
        }
        for (long id : ids) api.awaitResult(student,id);
    }
}
