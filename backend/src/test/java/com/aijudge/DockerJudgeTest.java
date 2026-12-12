package com.aijudge;

import com.aijudge.config.Settings;
import com.aijudge.judge.*;
import com.aijudge.problem.Problem;
import com.aijudge.testcase.TestCase;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named="TEST_DOCKER", matches="true")
class DockerJudgeTest {
    final JsonMapper json = JsonMapper.builder().build();
    final DockerJudgeExecutor docker = new DockerJudgeExecutor(new Settings(null,null,false,
            Settings.JudgeMode.DOCKER,Settings.LlmMode.MOCK,null,null,null,"ai-judge-cpp:1"),json);

    @Test
    void actualExecutionsMatchAllFixtures() throws Exception {
        Fixtures data = new Fixtures(json);
        var mock = new MockJudgeExecutor(data);
        int count = 0;
        for (var task : data.tasks()) {
            var cases = new ArrayList<TestCase>();
            for (var c : task.cases())
                cases.add(new TestCase(cases.size()+1,1,c.inputData(),c.expectedOutput(),c.kind(),c.visible(),c.feature()));
            var p = new Problem(1,1,task.title(),task.description(),"EASY",task.inputSpec(),task.outputSpec(),
                    task.examples().getFirst().source(),2000,256,"PUBLISHED",2,task.code());
            var snapshot = new JudgeExecutor.Snapshot(p,cases);
            for (var sample : task.examples()) {
                String name = task.code() + "/" + sample.kind();
                var actual = docker.execute(snapshot,sample.source(),()->{});
                var expected = mock.execute(snapshot,sample.source(),()->{});
                System.out.println(name + " " + actual.verdict());
                assertThat(actual.verdict()).as(name).isEqualTo(expected.verdict());
                assertThat(actual.cases()).as(name).extracting(JudgeExecutor.Trial::verdict)
                        .containsExactlyElementsOf(expected.cases().stream().map(JudgeExecutor.Trial::verdict).toList());
                count++;
            }
        }
        assertThat(count).isEqualTo(30);
    }

    @Test
    void enforcesMemoryAndOutputLimits() throws Exception {
        var p = new Problem(1,1,"limits","limits","EASY","-","-","",2000,64,"PUBLISHED",1,null);
        var snap = new JudgeExecutor.Snapshot(p,List.of(new TestCase(1,1,"","","NORMAL",true,null)));
        String output = "#include <cstdio>\nint main(){for(int i=0;i<1200000;i++) putchar('a');}";
        String memory = "int main(){volatile char *p=new char[134217728]; for(int i=0;i<134217728;i+=4096)p[i]=1;}";
        assertThat(docker.execute(snap,output,()->{}).verdict()).isEqualTo("OLE");
        assertThat(docker.execute(snap,memory,()->{}).verdict()).isEqualTo("MLE");
    }
}
