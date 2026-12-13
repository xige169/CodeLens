package com.aijudge.judge;

import com.aijudge.config.Settings;
import com.aijudge.testcase.TestCase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class DockerJudgeExecutor implements JudgeExecutor {
    private final Settings config;
    private final JsonMapper json;
    private final String socket;
    public DockerJudgeExecutor(Settings config, JsonMapper json) {
        this(config, json, "");
    }

    @Autowired
    public DockerJudgeExecutor(Settings config, JsonMapper json,
            @Value("${JUDGE_SOCKET:}") String socket) {
        this.socket=socket;
        this.config=config;
        this.json=json;
    }

    record Response(String verdict, String data, long elapsedMs, long memoryKb, String compiler) {}

    public boolean isolated() { return !socket.isEmpty(); }

    public void checkWorker() throws IOException {
        JudgePipe.probe(socket, config.image());
    }

    public Result execute(Snapshot s, String source, Runnable running) throws Exception {
        if (isolated()) return JudgePipe.execute(socket,config.image(),s,source,running);
        return local(s,source,running);
    }

    private Result local(Snapshot s, String source, Runnable running) throws Exception {
        Response compilation = invoke("compile",source,"",15000,768);
        String env = config.image()+" GCC "+compilation.compiler()+" -std=c++17 -O2";
        if ("CE".equals(compilation.verdict())) return JudgeExecutor.noExecution(s,env,"CE",compilation.data());
        if (!"OK".equals(compilation.verdict())) throw new IOException("编译环境异常");
        running.run();
        var trials = new ArrayList<Trial>();
        for (var c : s.cases()) {
            var r = invoke("run",c.inputData(),compilation.data(),s.problem().timeLimitMs(),s.problem().memoryMb());
            trials.add(trial(c,r));
        }
        return JudgeExecutor.compiled(s,env,trials);
    }

    static Trial trial(TestCase c, Response r) throws IOException {
        String verdict = switch (r.verdict()) {
            case "OK" -> JudgeExecutor.compare(c.expectedOutput(),r.data());
            case "RE","MLE","OLE","TLE" -> r.verdict();
            default -> throw new IOException("判题环境异常");
        };
        return new Trial(c.id(),verdict,r.data(),r.elapsedMs(),r.memoryKb());
    }

    Response invoke(String action, String data, String binary, int timeout, int memory) throws Exception {
        String name = "aijudge-" + UUID.randomUUID();
        var process = new ProcessBuilder("docker","run","--rm","--pull=never","-i","--name",name,
                "--network=none","--read-only","--cap-drop=ALL","--security-opt=no-new-privileges",
                "--user=65534:65534","--pids-limit=32","--cpus=1","--memory="+memory+"m",
                "--memory-swap="+memory+"m","--tmpfs=/work:rw,exec,nosuid,nodev,size=64m,mode=1777",
                "--tmpfs=/tmp:rw,noexec,nosuid,nodev,size=64m,mode=1777",config.image())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var output = threads.submit(() -> {
                try (var stdin = process.getOutputStream()) {
                    stdin.write(json.writeValueAsBytes(Map.of("action",action,"data",data,"binary",binary,"timeoutMs",timeout)));
                }
                return process.getInputStream().readNBytes(16*1024*1024);
            });
            try {
                if (!process.waitFor(timeout+15000L,TimeUnit.MILLISECONDS)) throw new IOException("容器响应超时");
                if (process.exitValue()!=0) throw new IOException("容器执行失败");
                return json.readValue(output.get(5,TimeUnit.SECONDS),Response.class);
            } finally {
                if (process.isAlive()) {
                    process.destroyForcibly();
                    new ProcessBuilder("docker","rm","-f",name).start().waitFor(5,TimeUnit.SECONDS);
                }
            }
        }
    }
}
