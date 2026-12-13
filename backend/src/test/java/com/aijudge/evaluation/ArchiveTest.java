package com.aijudge.evaluation;

import com.aijudge.submission.Records.Dimension;
import com.aijudge.submission.Records.Entry;
import com.aijudge.user.User;
import java.math.BigDecimal;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

class ArchiveTest {
    private Entry round(long id, String version) {
        return new Entry(id,2,3,4,5,6L,"RULE_LLM","COMPLETED","DOCKER","ONLINE",true,
                BigDecimal.TEN,true,version,"1.0",null,null,null,"WA","求和","student");
    }

    @Test
    void onlineStudentReadsEachRoundsOwnRules(@TempDir Path dir) throws Exception {
        var json = JsonMapper.builder().build();
        var current = new Standards(json);
        var archive = new HashMap<>(current.rubric());
        archive.put("version","old");
        archive.put("metrics",Map.of("algorithm",new Standards.Metric("logic","旧算法",9)));
        archive.put("categories",Map.of("BOUNDARY_ERROR",new Standards.Category("旧边界",
                Map.of("NUMERIC_OVERFLOW","旧溢出"))));
        Files.write(Files.createDirectory(dir.resolve("standards")).resolve("old.json"),json.writeValueAsBytes(archive));
        var thread = Thread.currentThread();
        var parent = thread.getContextClassLoader();
        Standards rules;
        try (var loader = new URLClassLoader(new java.net.URL[]{dir.toUri().toURL()},parent)) {
            thread.setContextClassLoader(loader);
            rules = new Standards(json);
        } finally {
            thread.setContextClassLoader(parent);
        }
        var report = new StudentReport(rules,json);
        var user = new User(3,"student",null,"STUDENT",true);
        var tags = List.of(new Diagnosis.Tag("BOUNDARY_ERROR","NUMERIC_OVERFLOW",true,"HYBRID",null,
                "private","private",List.of(),List.of(9L),0.9,"CONFIRMED"));
        var dims = List.of(new Dimension("logic",BigDecimal.ONE,20,"{\"algorithm\":{\"points\":1}}"));
        var old = round(1,"old");
        var latest = round(2,Standards.VERSION);
        var missing = round(3,"missing");
        assertThat(report.tags(user,old,tags).getFirst().reason()).isEqualTo("旧溢出");
        assertThat(report.tags(user,latest,tags).getFirst().reason()).isEqualTo("数值溢出");
        assertThat(report.tags(user,missing,tags).getFirst().reason()).isEqualTo("NUMERIC_OVERFLOW");
        assertThat(report.dimensions(user,latest,dims).getFirst().basis()).isEqualTo("算法思路 1/8");
        assertThat(report.dimensions(user,missing,dims).getFirst().basis()).isEqualTo("algorithm 1");
        assertThat(report.dimensions(user,old,dims).getFirst()).isEqualTo(new Dimension("logic",BigDecimal.ONE,20,"旧算法 1/9"));
    }
}
