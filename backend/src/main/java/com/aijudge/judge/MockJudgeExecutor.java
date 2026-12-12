package com.aijudge.judge;

import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class MockJudgeExecutor implements JudgeExecutor {
    private final Fixtures data;
    public MockJudgeExecutor(Fixtures data) { this.data=data; }

    public Result execute(Snapshot s, String source, Runnable running) {
        var sample = data.match(s,source);
        if (sample.isEmpty()) return JudgeExecutor.noExecution(s,"mock-v1","SYSTEM_ERROR","没有匹配题目版本和源码哈希的模拟数据");
        var e = sample.get();
        if (e.kind().equals("CE"))
            return JudgeExecutor.noExecution(s,"mock-v1","CE","main.cpp:" + e.line() + ": error: 'cinn' was not declared");
        running.run();
        var results = new ArrayList<Trial>();
        for (var c : s.cases()) {
            String output = e.outputs().isEmpty() ? "" : e.outputs().get(results.size());
            String verdict = e.outputs().isEmpty() ? e.kind() : JudgeExecutor.compare(c.expectedOutput(),output);
            results.add(new Trial(c.id(),verdict,output,null,null));
        }
        return JudgeExecutor.compiled(s,"mock-v1",results);
    }
}
