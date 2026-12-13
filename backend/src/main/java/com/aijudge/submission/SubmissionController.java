package com.aijudge.submission;

import com.aijudge.common.Id;
import com.aijudge.config.Settings;
import com.aijudge.llm.ModelSettings;
import com.aijudge.evaluation.Standards;
import com.aijudge.judge.*;
import com.aijudge.problem.ProblemMapper;
import com.aijudge.user.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.json.JsonMapper;
import static com.aijudge.common.Errors.*;

@RestController
@RequestMapping("/api/v1/submissions")
@Transactional
public class SubmissionController {
    private final ProblemMapper problems;
    private final Records db;
    private final ModelSettings models;
    private final Settings config;
    private final JsonMapper json;
    private final SubmissionCapacity capacity;

    public SubmissionController(ProblemMapper problems, Records db, Settings config, JsonMapper json, ModelSettings models,
                                SubmissionCapacity capacity) {
        this.capacity=capacity;
        this.models=models;
        this.problems=problems;
        this.db=db;
        this.config=config;
        this.json=json;
    }

    @Schema(name="SubmissionInput")
    public record Input(@Positive long problemId, @NotBlank @Size(max=65536) String sourceCode,
                        @Pattern(regexp="CPP17") String language,
                        @Schema(minimum="1", description="省略则使用当前版本。与已发布题目版本不符时返回 409，不创建提交。")
                        @Positive @JsonDeserialize(using=RevisionDeserializer.class) Integer revision, Boolean allowOnline) {}

    // Jackson otherwise truncates 2.5 to 2, silently accepting a malformed version check.
    static class RevisionDeserializer extends ValueDeserializer<Integer> {
        @Override public Integer deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT))
                return (Integer) context.handleUnexpectedToken(Integer.class,parser);
            return parser.getIntValue();
        }
    }

    @PostMapping
    @Transactional(isolation=Isolation.READ_COMMITTED)
    @io.swagger.v3.oas.annotations.Operation(description="超过学生在途提交上限时返回 429，不保存新的提交或评测。")
    @PreAuthorize("hasRole('STUDENT')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String,Long> submit(@AuthenticationPrincipal User user, @Valid @RequestBody Input input) {
        var p=found(problems.find(input.problemId(),true));
        require(p.status().equals("PUBLISHED"),"题目未发布");
        if (input.revision()!=null && input.revision()!=p.revision())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"题目版本已变更，请保存源码并重新加载题目");
        var mode=models.lockMode();
        if (mode==Settings.LlmMode.ONLINE && !Boolean.TRUE.equals(input.allowOnline()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"在线模型已启用，请核对源码发送提示后重新提交");
        // The model_settings row serializes both admission and enqueue across problems.
        // READ_COMMITTED ensures a waiter counts earlier commits even after another query.
        capacity.requireSlot(user.id());
        var snapshot=new JudgeExecutor.Snapshot(p,problems.cases(p.id(),null,null));
        Id key=new Id();
        db.submit(key,user.id(),p.id(),p.revision(),input.sourceCode(),Fixtures.hash(input.sourceCode()),
                json.writeValueAsString(snapshot));
        return enqueue(key.id,null,config.judgeMode().name(),mode);
    }

    @PostMapping("/{id}/evaluations")
    @PreAuthorize("hasRole('TEACHER')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String,Long> repeat(@PathVariable long id) {
        // Serialize the check and enqueue with the same lock as model changes.
        // Read latest only after acquiring it so a concurrent repeat is visible.
        var mode=models.lockMode();
        var e=found(db.latest(id));
        if (e.finishedAt()==null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"该提交已有评测正在处理，请等待完成后再复评");
        require(e.judgeId()!=null && !db.judge(e.judgeId()).verdict().equals("SYSTEM_ERROR"),"尚无可复用的执行证据");
        return enqueue(id,e.judgeId(),e.judgeMode(),mode);
    }

    private Map<String,Long> enqueue(long submissionId, Long judgeId, String judgeMode, Settings.LlmMode mode) {
        Id key=new Id();
        db.enqueue(key,submissionId,judgeId,judgeMode,mode.name(),Standards.VERSION,Standards.PROMPT);
        return Map.of("submissionId",submissionId,"evaluationId",key.id);
    }
}
