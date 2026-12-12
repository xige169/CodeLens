package com.aijudge.submission;

import com.aijudge.common.Page;
import com.aijudge.evaluation.*;
import com.aijudge.evaluation.Diagnosis.Tag;
import com.aijudge.judge.JudgeExecutor.Snapshot;
import com.aijudge.llm.LlmClient.Feedback;
import com.aijudge.submission.Records.*;
import com.aijudge.user.User;
import jakarta.validation.Valid;
import java.util.*;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;
import static com.aijudge.common.Errors.found;

@RestController
@RequestMapping("/api/v1")
public class HistoryController {
    private final Records db;
    private final JsonMapper json;
    private final StudentReport report;

    public HistoryController(Records db, JsonMapper json, StudentReport report) {
        this.db=db;
        this.json=json;
        this.report=report;
    }

    private Submission owned(User user, long id) {
        var s=found(db.submission(id));
        return found(user.teacher() || s.studentId()==user.id() ? s : null);
    }

    private Entry entry(User user, long id) {
        var e=found(db.entry(id));
        return found(user.teacher() || e.studentId()==user.id() ? e : null);
    }

    private Long owner(User user, HistoryFilter filter) {
        return user.teacher() ? filter.studentId() : Long.valueOf(user.id());
    }

    @GetMapping({"/submissions","/problems/{id}/submissions"})
    public Page<Item> submissions(@AuthenticationPrincipal User user, @Valid @ParameterObject HistoryFilter f,
                                  @PathVariable(name="id",required=false) Long problem) {
        Long student=owner(user,f);
        if (problem==null) problem=f.problemId();
        return new Page<>(f.page(),f.pageSize(),db.countSubmissions(f,student,problem),
                db.submissions(f,student,problem,f.offset(),f.pageSize()));
    }

    @GetMapping("/submissions/{id}")
    public Map<String,Object> submission(@AuthenticationPrincipal User user, @PathVariable long id) {
        var s=owned(user,id);
        var snap=json.readValue(s.snapshot(),Snapshot.class);
        return Map.of("id",id,"studentId",s.studentId(),"sourceCode",s.sourceCode(),"language",s.language(),
                "createdAt",s.createdAt(),"problem",snap.problem().view(),"revision",s.revision(),
                "snapshot",user.teacher()?snap:snap.cases().stream().filter(c -> c.visible()).toList());
    }

    @GetMapping("/submissions/{id}/status")
    public Entry latest(@AuthenticationPrincipal User user, @PathVariable long id) {
        owned(user,id);
        return found(db.latest(id));
    }

    @GetMapping({"/evaluations","/problems/{id}/evaluations"})
    public Page<Entry> evaluations(@AuthenticationPrincipal User user, @Valid @ParameterObject HistoryFilter f,
                                   @PathVariable(name="id",required=false) Long problem) {
        return page(user,f,problem==null?f.problemId():problem,f.submissionId());
    }

    @GetMapping("/submissions/{id}/evaluations")
    public Page<Entry> repeats(@AuthenticationPrincipal User user, @Valid @ParameterObject HistoryFilter f,
                               @PathVariable long id) {
        owned(user,id);
        return page(user,f,f.problemId(),id);
    }

    private Page<Entry> page(User user, HistoryFilter f, Long problem, Long submission) {
        Long student=owner(user,f);
        return new Page<>(f.page(),f.pageSize(),db.countEvaluations(f,student,problem,submission),
                db.evaluations(f,student,problem,submission,f.offset(),f.pageSize()));
    }

    @GetMapping("/submissions/{id}/judge-results")
    public List<Judge> judges(@AuthenticationPrincipal User user, @PathVariable long id) {
        owned(user,id);
        return db.judges(id);
    }

    @GetMapping("/judge-results/{id}")
    public Judge judge(@AuthenticationPrincipal User user, @PathVariable long id) {
        var j=found(db.judge(id));
        owned(user,j.submissionId());
        return j;
    }

    @GetMapping("/judge-results/{id}/cases")
    public List<Map<String,Object>> cases(@AuthenticationPrincipal User user, @PathVariable long id) {
        var j=found(db.judge(id));
        var snap=json.readValue(owned(user,j.submissionId()).snapshot(),Snapshot.class);
        var results=db.trials(id);
        List<Map<String,Object>> rows=new ArrayList<>();
        for (int i=0;i<results.size();i++) {
            var c=snap.cases().get(i);
            var t=results.get(i);
            Map<String,Object> row=new LinkedHashMap<>();
            row.put("caseId",t.caseId());
            row.put("verdict",t.verdict());
            row.put("kind",c.kind());
            row.put("visible",c.visible());
            row.put("feature",c.feature());
            if (user.teacher() || c.visible()) {
                row.put("inputData",c.inputData());
                row.put("expectedOutput",c.expectedOutput());
                row.put("actualOutput",t.actualOutput());
                row.put("elapsedMs",t.elapsedMs());
                row.put("memoryKb",t.memoryKb());
            }
            rows.add(row);
        }
        return rows;
    }

    @GetMapping("/evaluations/{id}/status")
    public Entry status(@AuthenticationPrincipal User user, @PathVariable long id) { return entry(user,id); }

    @GetMapping("/evaluations/{id}/dimensions")
    public List<Dimension> dimensions(@AuthenticationPrincipal User user, @PathVariable long id) {
        return report.dimensions(user,entry(user,id),db.dimensions(id));
    }

    private List<Tag> tags(User user, Entry e) {
        var rows=db.errors(e.id()).stream().map(s -> json.readValue(s,Tag.class)).toList();
        return report.tags(user,e,rows);
    }

    @GetMapping("/evaluations/{id}/errors")
    public List<Tag> errors(@AuthenticationPrincipal User user, @PathVariable long id) {
        return tags(user,entry(user,id));
    }

    private Feedback feedback(User user, Entry e, List<Tag> tags) {
        String value=db.readFeedback(e.id());
        if (value==null) return null;
        return report.feedback(user,e,tags,json.readValue(value,Feedback.class));
    }

    @GetMapping("/evaluations/{id}/feedback")
    public Feedback feedback(@AuthenticationPrincipal User user, @PathVariable long id) {
        var e=entry(user,id);
        return feedback(user,e,tags(user,e));
    }

    @GetMapping("/evaluations/{id}")
    public Map<String,Object> detail(@AuthenticationPrincipal User user, @PathVariable long id) {
        var e=entry(user,id);
        var data=new LinkedHashMap<String,Object>();
        data.put("evaluationId",id);
        data.put("submissionId",e.submissionId());
        data.put("judgeId",e.judgeId());
        data.put("strategy",e.strategy());
        data.put("status",e.status());
        data.put("judgeMode",e.judgeMode());
        data.put("llmMode",e.llmMode());
        data.put("scoreValid",e.scoreValid());
        data.put("diagnosticValid",e.diagnosticValid());
        data.put("totalScore",e.totalScore());
        var scores=new LinkedHashMap<String,Object>();
        for (String name : List.of("correctness","boundary","logic","quality")) scores.put(name,null);
        for (var d : db.dimensions(id)) scores.put(d.dimension(),d.score());
        data.put("scores",scores);
        if (e.judgeId()!=null) {
            var j=db.judge(e.judgeId());
            data.put("testSummary",json.readTree(j.summary()));
            data.put("verdict",j.verdict());
        }
        var tags=tags(user,e);
        data.put("primaryError",tags.stream().filter(Tag::isPrimary).findFirst().orElse(null));
        data.put("secondaryErrors",tags.stream().filter(t -> !t.isPrimary()).toList());
        data.put("feedback",feedback(user,e,tags));
        data.put("ruleVersion",e.ruleVersion());
        data.put("promptVersion",e.promptVersion());
        data.put("createdAt",e.createdAt());
        data.put("failure",e.failure());
        return data;
    }
}
