package com.aijudge.judge;

import com.aijudge.config.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static com.aijudge.judge.JudgePipeTest.*;

@EnabledIfEnvironmentVariable(named="TEST_JUDGE_SOCKET", matches=".+")
class IsolatedJudgeTest {
    @Test void subprocessExecutesOnlyTheCompilerAndCases() throws Exception {
        var path = System.getenv("TEST_JUDGE_SOCKET");
        var config = new Settings(null,null,false,Settings.JudgeMode.DOCKER,IMAGE);
        var judge = new DockerJudgeExecutor(config,JsonMapper.builder().build(),path);
        judge.checkWorker();
        var code = """
                #include <iostream>
                #include <string>
                int main(){std::string s;std::cin >> s;std::cout << (s=="甲" ? 4 : 9);}
                """;
        var result = judge.execute(SAMPLE,code,() -> {});
        assertThat(result.verdict()).isEqualTo("AC");
        assertThat(result.cases()).extracting(JudgeExecutor.Trial::actualOutput).containsExactly("4","9");
        assertThat(judge.execute(SAMPLE,"int main(",() -> fail("unexpected case execution")).verdict()).isEqualTo("CE");
        assertThatThrownBy(() -> JudgePipe.probe(path,"different-image")).isInstanceOf(java.io.IOException.class);
        judge.checkWorker();
    }
}
