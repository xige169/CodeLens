package com.aijudge.submission;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Called inside the admission transaction, with the model settings row already locked. */
@Component
final class SubmissionCapacity {
    private final JdbcTemplate db;
    private final int limit;

    SubmissionCapacity(JdbcTemplate db, @Value("${app.student-active-limit:${STUDENT_ACTIVE_LIMIT:3}}") int limit) {
        if (limit < 1 || limit > 100)
            throw new IllegalArgumentException("STUDENT_ACTIVE_LIMIT 必须在 1 到 100 之间");
        this.db = db;
        this.limit = limit;
    }

    void requireSlot(long studentId) {
        // Only count the first evaluation of each submission. A later teacher review
        // reuses judge evidence and should never consume the student's capacity.
        boolean full = Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM evaluation e JOIN submission s ON s.id=e.submission_id
                    WHERE s.student_id=? AND e.status IN ('PENDING','COMPILING','RUNNING','EVALUATING')
                      AND e.id=(SELECT MIN(first_eval.id) FROM evaluation first_eval
                                WHERE first_eval.submission_id=s.id)
                    LIMIT 1 OFFSET ?
                )
                """, Boolean.class, studentId, limit - 1));
        if (full) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "你已有 " + limit + " 份提交正在排队或评测。本次未提交，请到提交记录查看进度，完成后再试。");
    }
}
