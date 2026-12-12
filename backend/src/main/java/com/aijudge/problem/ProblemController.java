package com.aijudge.problem;

import com.aijudge.common.*;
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
    public ProblemController(ProblemMapper db) { this.db = db; }

    @GetMapping
    public Page<Problem.View> list(@AuthenticationPrincipal User user,
            @RequestParam(defaultValue="1") @Min(1) @Max(1000000) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize) {
        boolean teacher = user.teacher();
        return new Page<>(page,pageSize,db.count(teacher),
                db.list(teacher,(page-1)*pageSize,pageSize).stream().map(Problem::view).toList());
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
