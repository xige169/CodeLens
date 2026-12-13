package com.aijudge.problem;

import com.aijudge.common.*;
import com.aijudge.config.Settings;
import com.aijudge.llm.ModelSettings;
import com.aijudge.judge.Fixtures;
import com.aijudge.testcase.TestCase;
import com.aijudge.user.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import static com.aijudge.common.Errors.*;

@RestController
@RequestMapping("/api/v1/problems")
public class ProblemController {
    private final ProblemMapper db;
    private final Fixtures fixtures;
    private final ModelSettings models;
    private final Settings settings;
    public ProblemController(ProblemMapper db, Fixtures fixtures, Settings settings, ModelSettings models) {
        this.models=models;
        this.db = db;
        this.fixtures = fixtures;
        this.settings = settings;
    }

    @GetMapping
    public Page<Problem.View> list(@AuthenticationPrincipal User user,
            @RequestParam(required=false) @Size(max=200) String title,
            @RequestParam(required=false) @Pattern(regexp="DRAFT|PUBLISHED|OFFLINE") String status,
            @RequestParam(defaultValue="1") @Min(1) @Max(1000000) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize) {
        boolean teacher = user.teacher();
        return new Page<>(page,pageSize,db.count(teacher,title,status),
                db.list(teacher,title,status,(page-1)*pageSize,pageSize).stream().map(Problem::view).toList());
    }

    public record DemoSource(String kind, String sourceCode) {}
    public record SubmissionOptions(Settings.JudgeMode judgeMode, Settings.LlmMode llmMode, List<DemoSource> examples) {}

    @GetMapping("/{id}/submission-options")
    public SubmissionOptions options(@PathVariable long id) {
        var p = found(db.find(id,false));
        found(p.status().equals("PUBLISHED") ? p : null);
        var mode=models.view().mode();
        List<DemoSource> examples = List.of();
        if (settings.judgeMode()==Settings.JudgeMode.MOCK) {
            examples = fixtures.examples(p)
                    .filter(e -> e.kind().equals("BOUNDARY") || e.kind().equals("LOGIC")
                            || (mode==Settings.LlmMode.MOCK && e.kind().equals("CE")))
                    .filter(e -> !e.source().equals(p.referenceCode()))
                    .map(e -> new DemoSource(e.kind(),e.source())).toList();
        }
        return new SubmissionOptions(settings.judgeMode(),mode,examples);
    }

    @GetMapping("/{id}")
    public Problem.View detail(@AuthenticationPrincipal User user, @PathVariable long id) {
        Problem p = found(db.find(id,false));
        return found(user.teacher() || p.status().equals("PUBLISHED") ? p.view() : null);
    }

    @GetMapping("/{id}/samples")
    @Transactional(readOnly=true)
    public List<TestCase> samples(@AuthenticationPrincipal User user, @PathVariable long id) {
        detail(user,id);
        return db.cases(id,null,true);
    }

    @PostMapping
    @PreAuthorize("hasRole('TEACHER')")
    @ResponseStatus(HttpStatus.CREATED)
    public Id create(@AuthenticationPrincipal User user, @Valid @RequestBody Problem.Input p) {
        Id key = new Id();
        db.create(key,user.id(),p,null);
        return key;
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('TEACHER')")
    @Transactional
    public void edit(@PathVariable long id, @Valid @RequestBody Problem.Input data) {
        found(db.find(id,true));
        db.edit(id,data);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('TEACHER')")
    @Transactional
    public void status(@PathVariable long id, @Valid @RequestBody Problem.Status change) {
        Problem p = found(db.find(id,true));
        if (change.status().equals("PUBLISHED")) {
            require(p.referenceCode()!=null && !p.referenceCode().isBlank(),"缺少参考答案");
            checkCases(db.cases(id,null,null));
        }
        db.status(id,change.status());
    }

    public static void checkCases(List<TestCase> cases) {
        require(cases.stream().anyMatch(c -> c.kind().equals("NORMAL")) &&
                cases.stream().anyMatch(c -> c.kind().equals("BOUNDARY")),"发布的题目须同时包含普通与边界用例");
    }

    @GetMapping("/{id}/reference")
    @PreAuthorize("hasRole('TEACHER')")
    public Problem.Reference reference(@PathVariable long id) {
        return new Problem.Reference(found(db.find(id,false)).referenceCode());
    }

    @PutMapping("/{id}/reference")
    @PreAuthorize("hasRole('TEACHER')")
    @Transactional
    public void reference(@PathVariable long id, @Valid @RequestBody Problem.Reference ref) {
        found(db.find(id,true));
        db.reference(id,ref.referenceCode());
    }
}
