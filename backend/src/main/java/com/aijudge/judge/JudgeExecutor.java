package com.aijudge.judge;

import com.aijudge.evaluation.Scoring.Summary;
import com.aijudge.problem.Problem;
import com.aijudge.testcase.TestCase;
import java.util.List;

public interface JudgeExecutor {
    record Snapshot(Problem problem, List<TestCase> cases) {}
    record Trial(long caseId, String verdict, String actualOutput, Long elapsedMs, Long memoryKb) {}
    record Result(String verdict, String compileLog, String environment, Summary summary, List<Trial> cases) {}

    Result execute(Snapshot snapshot, String source, Runnable running) throws Exception;

    static Result compiled(Snapshot s, String env, List<Trial> results) {
        int n = 0, b = 0, np = 0, bp = 0;
        String verdict = "AC";
        for (int i=0; i<s.cases.size(); i++) {
            boolean pass = results.get(i).verdict.equals("AC");
            if (!pass && verdict.equals("AC")) verdict = results.get(i).verdict;
            if (s.cases.get(i).kind().equals("NORMAL")) {
                n++;
                if (pass) np++;
            } else {
                b++;
                if (pass) bp++;
            }
        }
        return new Result(verdict,"",env,new Summary(np,n,bp,b),results);
    }

    static Result noExecution(Snapshot s, String env, String verdict, String message) {
        return new Result(verdict,message,env,new Summary(0,0,0,0),s.cases.stream()
                .map(c -> new Trial(c.id(),"NOT_RUN",null,null,null)).toList());
    }

    static String compare(String expected, String actual) {
        return expected.replace("\r\n","\n").stripTrailing().equals(actual.replace("\r\n","\n").stripTrailing())
                ? "AC" : "WA";
    }
}
