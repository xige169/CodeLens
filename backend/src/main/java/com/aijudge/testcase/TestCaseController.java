package com.aijudge.testcase;

import com.aijudge.common.Id;
import com.aijudge.problem.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import static com.aijudge.common.Errors.*;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('TEACHER')")
@Transactional
public class TestCaseController {
    private final ProblemMapper db;
    public TestCaseController(ProblemMapper db) { this.db=db; }

    @GetMapping("/problems/{id}/test-cases")
    public List<TestCase> list(@PathVariable long id,
            @RequestParam(required=false) @Pattern(regexp="NORMAL|BOUNDARY") String kind,
            @RequestParam(required=false) Boolean visible) {
        found(db.find(id,false));
        return db.cases(id,kind,visible);
    }

    @GetMapping("/test-cases/{id}")
    public TestCase detail(@PathVariable long id) { return found(db.findCase(id)); }

    private void revised(Problem p) {
        var cases = db.cases(p.id(),null,null);
        require(cases.size()<=100, "每题最多 100 个用例");
        if (p.status().equals("PUBLISHED")) ProblemController.checkCases(cases);
        db.revise(p.id());
    }

    @PostMapping("/problems/{id}/test-cases")
    @ResponseStatus(HttpStatus.CREATED)
    public Id add(@PathVariable long id, @Valid @RequestBody TestCase.Input data) {
        var p = found(db.find(id,true));
        Id key = new Id();
        db.addCase(key,id,data);
        revised(p);
        return key;
    }

    @PutMapping("/problems/{id}/test-cases")
    public void replace(@PathVariable long id, @RequestBody @Size(max=100) List<TestCase.@Valid @NotNull Input> cases) {
        var p = found(db.find(id,true));
        db.clearCases(id);
        for (var c : cases) db.addCase(new Id(),id,c);
        revised(p);
    }

    @PutMapping("/test-cases/{id}")
    public void update(@PathVariable long id, @Valid @RequestBody TestCase.Input data) {
        var p = found(db.find(detail(id).problemId(),true));
        db.editCase(id,data);
        revised(p);
    }

    @DeleteMapping("/test-cases/{id}")
    public void delete(@PathVariable long id) {
        var p = found(db.find(detail(id).problemId(),true));
        db.removeCase(id);
        revised(p);
    }
}
