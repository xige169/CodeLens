package com.aijudge.submission;

import com.aijudge.common.Id;
import com.aijudge.evaluation.HybridEvaluator.Call;
import com.aijudge.judge.JudgeExecutor.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface Records {
    record Submission(long id, long studentId, long problemId, int revision, String language,
                      String sourceCode, String sourceHash, String snapshot, LocalDateTime createdAt) {}
    record Item(long id, long studentId, long problemId, int revision, String language,
                LocalDateTime createdAt, long evaluationId, String status, String verdict,
                String judgeMode, String llmMode, boolean scoreValid, BigDecimal totalScore, String problemTitle, String studentName) {}
    record Entry(long id, long submissionId, long studentId, long problemId, int revision, Long judgeId, String strategy,
                 String status, String judgeMode, String llmMode, boolean scoreValid, BigDecimal totalScore,
                 boolean diagnosticValid, String ruleVersion, String promptVersion, String failure,
                 LocalDateTime createdAt, LocalDateTime finishedAt, String verdict, String problemTitle, String studentName) {}
    record Judge(long id, long submissionId, String judgeMode, String verdict, String compileLog,
                 String environment, String summary, LocalDateTime createdAt) {}
    record Dimension(String dimension, BigDecimal score, int maximum, String basis) {}
    @io.swagger.v3.oas.annotations.media.Schema(types={"object","null"})
    record ErrorCode(String category, String subtype) {}

    void submit(Id key, long studentId, long problemId, int revision, String source, String hash, String snapshot);
    void enqueue(Id key, long submissionId, Long judgeId, String judgeMode, String llmMode, String rule, String prompt);
    Submission submission(long id);
    Entry entry(long id);
    Entry latest(long submissionId);
    Long next();
    int claim(long id);
    void running(long id);
    int interrupted();
    void saveJudge(Id key, long submissionId, String mode, Result result, String summary);
    void saveTrial(long judgeId, Trial trial);
    void attach(long id, long judgeId);
    void dimension(long id, String name, Number score, int maximum, String basis);
    void error(long id, String category, String subtype, boolean primary, String verification, String details);
    void feedback(long id, String body);
    void logCall(long id, String prompt, Call call);
    void finish(long id, String status, BigDecimal total, boolean diagnosed, String failure);
    List<Item> submissions(HistoryFilter f, Long student, Long problem, int offset, int limit);
    long countSubmissions(HistoryFilter f, Long student, Long problem);
    List<Entry> evaluations(HistoryFilter f, Long student, Long problem, Long submission, int offset, int limit);
    long countEvaluations(HistoryFilter f, Long student, Long problem, Long submission);
    Judge judge(long id);
    List<Judge> judges(long submissionId);
    List<Trial> trials(long judgeId);
    List<Dimension> dimensions(long id);
    List<String> errors(long id);
    ErrorCode primaryError(long id);
    String readFeedback(long id);
}
