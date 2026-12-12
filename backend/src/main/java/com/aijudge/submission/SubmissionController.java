package com.aijudge.submission;

import com.aijudge.common.Id;
import com.aijudge.config.Settings;
import com.aijudge.evaluation.Standards;
import com.aijudge.judge.*;
import com.aijudge.problem.ProblemMapper;
import com.aijudge.user.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;
import static com.aijudge.common.Errors.*;

@RestController
@RequestMapping("/api/v1/submissions")
@Transactional
public class SubmissionController {
    private final ProblemMapper problems;
    private final Records db;
    private final Settings config;
    private final JsonMapper json;

    public SubmissionController(ProblemMapper problems, Records db, Settings config, JsonMapper json) {
        this.problems=problems;
        this.db=db;
        this.config=config;
        this.json=json;
    }

    @io.swagger.v3.oas.annotations.media.Schema(name="SubmissionInput")
    public record Input(@Positive long problemId, @NotBlank @Size(max=65536) String sourceCode,
                        @Pattern(regexp="CPP17") String language) {}

    @PostMapping
    @PreAuthorize("hasRole('STUDENT')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String,Long> submit(@AuthenticationPrincipal User user, @Valid @RequestBody Input input) {
        var p=found(problems.find(input.problemId(),true));
        require(p.status().equals("PUBLISHED"),"题目未发布");
        var snapshot=new JudgeExecutor.Snapshot(p,problems.cases(p.id(),null,null));
        Id key=new Id();
        db.submit(key,user.id(),p.id(),p.revision(),input.sourceCode(),Fixtures.hash(input.sourceCode()),
                json.writeValueAsString(snapshot));
        return enqueue(key.id,null,config.judgeMode().name());
    }

    @PostMapping("/{id}/evaluations")
    @PreAuthorize("hasRole('TEACHER')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String,Long> repeat(@PathVariable long id) {
        var e=found(db.latest(id));
        require(e.judgeId()!=null && !db.judge(e.judgeId()).verdict().equals("SYSTEM_ERROR"),"尚无可复用的执行证据");
        return enqueue(id,e.judgeId(),e.judgeMode());
    }

    private Map<String,Long> enqueue(long submissionId, Long judgeId, String judgeMode) {
        Id key=new Id();
        db.enqueue(key,submissionId,judgeId,judgeMode,config.llmMode().name(),Standards.VERSION,Standards.PROMPT);
        return Map.of("submissionId",submissionId,"evaluationId",key.id);
    }
}
