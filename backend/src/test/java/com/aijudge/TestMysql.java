package com.aijudge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Runs only on the test classpath. Each test application gets its own MySQL server. */
@Component
@Profile("test")
class TestMysql implements JdbcConnectionDetails, AutoCloseable {
    private final String url;
    private final String username;
    private final String password;
    private final String container;

    TestMysql(@Value("${TEST_DB_URL:}") String externalUrl,
              @Value("${TEST_DB_USER:ai_judge}") String externalUser,
              @Value("${TEST_DB_PASSWORD:}") String externalPassword) throws Exception {
        if (!externalUrl.isBlank()) {
            if (!externalUrl.startsWith("jdbc:mysql:")) throw new IllegalArgumentException("TEST_DB_URL 需要 MySQL 测试库");
            url = externalUrl;
            username = externalUser;
            password = externalPassword;
            container = null;
            return;
        }
        username = "ai_judge_test";
        password = UUID.randomUUID().toString();
        container = docker("run", "--detach", "--rm", "--publish", "127.0.0.1::3306",
                "--tmpfs", "/var/lib/mysql", "--env", "MYSQL_RANDOM_ROOT_PASSWORD=yes",
                "--env", "MYSQL_DATABASE=ai_judge_test", "--env", "MYSQL_USER=" + username,
                "--env", "MYSQL_PASSWORD", "--env", "TZ=Asia/Shanghai", "docker.io/library/mysql:8.0");
        try {
            String address = docker("port", container, "3306/tcp");
            url = "jdbc:mysql://" + address + "/ai_judge_test?characterEncoding=utf8&connectionTimeZone=Asia/Shanghai";
        } catch (Exception e) {
            close();
            throw e;
        }
    }

    private String docker(String... args) throws IOException, InterruptedException {
        var builder = new ProcessBuilder("docker").redirectError(ProcessBuilder.Redirect.INHERIT);
        builder.command().addAll(java.util.List.of(args));
        builder.environment().put("MYSQL_PASSWORD", password);
        var process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        if (process.waitFor() != 0) throw new IOException("测试 MySQL 容器操作失败: docker " + args[0]);
        return output;
    }

    @Override public String getJdbcUrl() { return url; }
    @Override public String getUsername() { return username; }
    @Override public String getPassword() { return password; }

    @Override public void close() throws Exception {
        if (container != null) docker("stop", container);
    }
}
