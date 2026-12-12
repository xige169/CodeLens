package com.aijudge.llm;

import com.aijudge.judge.JudgeExecutor.*;
import java.util.*;

public interface LlmClient {
    record Mark(Integer points, String basis) {}
    record Issue(String category, String subtype, Integer startLine, Integer endLine, String excerpt,
                 List<Long> caseIds, String reason, String suggestion, Double confidence) {}
    record Feedback(String summary, List<String> strengths, List<String> improvements) {}
    record Review(Map<String,Mark> marks, List<Issue> issues, Feedback feedback) {}
    record Request(Snapshot snapshot, String source, Result result, String body) {}
    record Response(int status, String body) {}

    Response complete(Request request) throws Exception;
}
