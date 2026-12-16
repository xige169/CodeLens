package com.aijudge.problem;

import com.aijudge.user.User;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import static com.aijudge.common.Errors.found;

@RestController
@RequestMapping("/api/v1/practice")
@PreAuthorize("hasRole('STUDENT')")
public class PracticeController {
    public record Exercise(long id, String title, String description, String difficulty, int revision,
                           int timeLimitMs, int memoryMb, boolean bookmarked, int attempts, boolean passed,
                           boolean simulatedPass, BigDecimal bestScore, Long bestEvaluationId, boolean simulatedScore,
                           Long lastSubmissionId, Long lastEvaluationId, LocalDateTime lastSubmittedAt,
                           String lastStatus, String lastVerdict, boolean inProgress, String alias) {}

    private final ProblemMapper problems;

    public PracticeController(ProblemMapper problems) { this.problems=problems; }

    @GetMapping
    public List<Exercise> practice(@AuthenticationPrincipal User user) {
        return problems.practice(user.id());
    }

    @PutMapping("/{id}/bookmark")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void bookmark(@AuthenticationPrincipal User user, @PathVariable long id) {
        var problem=found(problems.find(id,true));
        found(problem.status().equals("PUBLISHED") ? problem : null);
        problems.bookmark(user.id(),id);
    }

    @DeleteMapping("/{id}/bookmark")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal User user, @PathVariable long id) {
        problems.unbookmark(user.id(),id);
    }
}
