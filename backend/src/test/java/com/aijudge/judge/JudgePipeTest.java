package com.aijudge.judge;

import com.aijudge.config.Settings;
import com.aijudge.judge.DockerJudgeExecutor.Response;
import com.aijudge.judge.JudgeExecutor.*;
import com.aijudge.problem.Problem;
import com.aijudge.testcase.TestCase;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Timeout(20)
class JudgePipeTest {
    static final String IMAGE = "ai-judge-cpp:1";
    static final String CODE = "int main(){return 0;}";
    static final Snapshot SAMPLE = new Snapshot(
            new Problem(1,1,"title","desc","EASY","","","reference",2000,256,"PUBLISHED",1,null),
            List.of(new TestCase(1,1,"甲","4","NORMAL",true,null),
                    new TestCase(2,1,"乙","9","BOUNDARY",false,null)));

    // Local test channels exercise the same stream protocol on platforms without AF_UNIX.
    private Result exchange(DockerJudgeExecutor docker, Runnable running, Snapshot sample) throws Exception {
        try (var server = ServerSocketChannel.open().bind(new InetSocketAddress("127.0.0.1",0));
             var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var worker = workers.submit(() -> {
                try (var client = server.accept()) {
                    JudgePipe.serve(client,IMAGE,docker);
                }
                return null;
            });
            try (var channel = SocketChannel.open(server.getLocalAddress())) {
                JudgePipe pipe = new JudgePipe(channel);
                try {
                    var result = pipe.submit(sample,CODE,running,IMAGE);
                    worker.get(5,TimeUnit.SECONDS);
                    return result;
                } finally { pipe.cancel(); }
            }
        }
    }

    @Test void streamsInputsAndScoresInTheApi() throws Exception {
        var docker = mock(DockerJudgeExecutor.class);
        var count = new AtomicInteger();
        when(docker.invoke("compile",CODE,"",15000,768)).thenReturn(new Response("OK","binary",1,1,"14"));
        when(docker.invoke("run","甲","binary",2000,256)).thenReturn(new Response("OK","4\n",2,3,""));
        when(docker.invoke("run","乙","binary",2000,256)).thenReturn(new Response("OK","8\n",3,4,""));
        var actual = exchange(docker,count::incrementAndGet,SAMPLE);
        assertThat(actual.verdict()).isEqualTo("WA");
        assertThat(actual.cases()).extracting(Trial::verdict).containsExactly("AC","WA");
        assertThat(actual.environment()).isEqualTo(IMAGE+" GCC 14 -std=c++17 -O2");
        assertThat(count.get()).isOne();
    }

    @Test void compilationFailureSendsNoCases() throws Exception {
        var docker = mock(DockerJudgeExecutor.class);
        when(docker.invoke("compile",CODE,"",15000,768)).thenReturn(new Response("CE","编译失败",1,1,"14"));
        var actual = exchange(docker,() -> fail("must not start cases"),SAMPLE);
        assertThat(actual.verdict()).isEqualTo("CE");
        assertThat(actual.compileLog()).isEqualTo("编译失败");
        assertThat(actual.cases()).extracting(Trial::verdict).containsOnly("NOT_RUN");
        verify(docker).invoke("compile",CODE,"",15000,768);
        verifyNoMoreInteractions(docker);
    }

    @Test void emptyJobNeverLaunchesDocker() {
        var docker = mock(DockerJudgeExecutor.class);
        assertThatThrownBy(() -> exchange(docker,() -> {},new Snapshot(SAMPLE.problem(),List.of())))
                .isInstanceOf(IOException.class);
        verifyNoInteractions(docker);
    }

    @Test void unavailableWorkerDoesNotFallBackToLocalDocker() throws Exception {
        var docker = spy(new DockerJudgeExecutor(new Settings(null,null,false,Settings.JudgeMode.DOCKER,IMAGE),
                null,"/nonexistent-codelens-worker/judge.sock"));
        assertThatThrownBy(() -> docker.execute(SAMPLE,CODE,() -> {}))
                .isInstanceOfAny(IOException.class, UnsupportedOperationException.class);
        verify(docker,never()).invoke(any(),any(),any(),anyInt(),anyInt());
    }
}
