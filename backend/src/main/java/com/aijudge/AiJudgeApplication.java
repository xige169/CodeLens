package com.aijudge;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@io.swagger.v3.oas.annotations.security.SecurityScheme(name="csrf",
        type=io.swagger.v3.oas.annotations.enums.SecuritySchemeType.APIKEY,
        in=io.swagger.v3.oas.annotations.enums.SecuritySchemeIn.HEADER, paramName="X-CSRF-TOKEN",
        description="从 GET /api/v1/auth/csrf 复制 token，登录后重新获取。")
@io.swagger.v3.oas.annotations.OpenAPIDefinition(
        info=@io.swagger.v3.oas.annotations.info.Info(title="AI 代码智能评测",version="1.0"),
        security=@io.swagger.v3.oas.annotations.security.SecurityRequirement(name="csrf"))
@SpringBootApplication(exclude=org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
@EnableScheduling
public class AiJudgeApplication {
    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--judge-worker")) {
            if (args.length != 2) throw new IllegalArgumentException("--judge-worker requires an absolute socket path");
            com.aijudge.judge.JudgeWorker.start(args[1]);
            return;
        }
        if (args.length == 2 && args[0].equals("--experiment-worker")) {
            com.aijudge.evaluation.ExperimentWorker.run(args[1]);
            return;
        }
        SpringApplication.run(AiJudgeApplication.class, args);
    }
}
