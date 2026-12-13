package com.aijudge.judge;

import com.aijudge.config.DeploymentChecks;
import com.aijudge.config.Settings;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import tools.jackson.databind.json.JsonMapper;

/** Separate Linux process. No Spring context, web listener, database, model or scheduler. */
public final class JudgeWorker {
    private JudgeWorker() {}

    public static void start(String address) {
        for (String key : System.getenv().keySet()) {
            if (key.startsWith("DB_") || key.startsWith("LLM_") || key.startsWith("TEACHER_")
                    || key.startsWith("APP_TEACHER") || key.startsWith("SPRING_DATASOURCE")
                    || key.startsWith("EXPERIMENT_DB_") || key.equals("APP_MODEL_KEY_FILE"))
                throw new IllegalStateException("请使用独立的判题进程环境，不要传入教学配置");
        }
        var path = Path.of(address);
        var image = System.getenv().getOrDefault("JUDGE_IMAGE", "ai-judge-cpp:1");
        try {
            DeploymentChecks.checkImage(image);
            var config = new Settings(null,null,false,Settings.JudgeMode.DOCKER,image);
            serve(path, image, new DockerJudgeExecutor(config, JsonMapper.builder().build()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("判题进程被中断");
        } catch (IOException e) {
            throw new IllegalStateException("无法启动本机判题进程", e);
        }
    }

    static void serve(Path path, String image, DockerJudgeExecutor docker) throws IOException, InterruptedException {
        if (!path.isAbsolute() || path.getParent() == null ||
                !Files.getPosixFilePermissions(path.getParent()).equals(PosixFilePermissions.fromString("rwxr-x---")))
            throw new IOException("判题进程要求权限为 0750 的独立目录和绝对路径");
        try (var server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
            // Never remove an existing socket: it might belong to a live process.
            server.bind(UnixDomainSocketAddress.of(path), 1);
            if (!Files.getOwner(path).equals(Files.getOwner(path.getParent())))
                throw new IOException("判题进程必须拥有独立目录");
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-rw----"));
            while (!Thread.currentThread().isInterrupted()) {
                try (var connection = server.accept()) {
                    JudgePipe.serve(connection, image, docker);
                } catch (InterruptedException e) {
                    throw e;
                } catch (Exception failure) {
                    if (!server.isOpen()) throw new IOException("判题监听已关闭");
                    // Do not log submitted code, test inputs or compiler diagnostics.
                    System.err.println("判题请求中断: " + failure.getClass().getSimpleName());
                }
            }
        }
    }
}
