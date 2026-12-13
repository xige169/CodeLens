package com.aijudge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app")
public record Settings(String teacher, String teacherPassword, boolean seed, JudgeMode judgeMode,
                       String image) {
    public enum JudgeMode { MOCK, DOCKER }
    public enum LlmMode { MOCK, ONLINE }
}
