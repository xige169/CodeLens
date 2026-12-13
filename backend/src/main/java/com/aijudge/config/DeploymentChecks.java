package com.aijudge.config;

import com.aijudge.judge.DockerJudgeExecutor;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Normal demo behavior remains separate from a deliberately selected deployment. */
@Component
@Profile("deployment")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DeploymentChecks implements ApplicationRunner {
    private final Settings settings;
    private final DockerJudgeExecutor judge;

    public DeploymentChecks(Settings settings, DockerJudgeExecutor judge) {
        this.judge = judge;
        this.settings = settings;
    }

    static void validate(Settings settings) {
        if (settings.seed() || settings.judgeMode() != Settings.JudgeMode.DOCKER)
            throw new IllegalStateException("deployment 模式要求 JUDGE_MODE=DOCKER 且禁用演示题目");
    }

    @Override
    public void run(ApplicationArguments args) throws InterruptedException {
        validate(settings);
        if (judge.isolated()) {
            try {
                judge.checkWorker();
                return;
            } catch (IOException e) {
                throw new IllegalStateException("无法连接隔离判题进程，请检查 JUDGE_SOCKET、权限和镜像版本", e);
            }
        }
        checkImage(settings.image());
    }

    public static void checkImage(String image) throws InterruptedException {
        Process docker;
        try {
            docker = new ProcessBuilder("docker", "image", "inspect", image)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException unavailable) {
            throw new IllegalStateException("deployment 模式找不到可执行的 Docker CLI");
        }
        try {
            if (!docker.waitFor(10, TimeUnit.SECONDS) || docker.exitValue() != 0)
                throw new IllegalStateException("无法访问 Docker 或找不到判题镜像，请检查服务权限与 JUDGE_IMAGE");
        } finally {
            if (docker.isAlive()) docker.destroyForcibly();
        }
    }
}
