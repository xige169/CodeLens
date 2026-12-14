package com.aijudge.submission;

import com.aijudge.submission.TriageMapper.Bucket;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import static com.aijudge.common.Errors.require;

@RestController
@RequestMapping("/api/v1/submissions")
@PreAuthorize("hasRole('TEACHER')")
public class TriageController {
    private final TriageMapper mapper;

    public TriageController(TriageMapper mapper) {
        this.mapper = mapper;
    }

    public record TriagePage(int page, int pageSize, long total, List<Records.Item> items, Map<Bucket, Long> counts) {}

    @GetMapping("/triage")
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    @Operation(summary="教师跟进：时间范围内每位学生每题每版的末次提交",
               description="先取末次提交及最新一轮评测，再应用结果筛选；counts 不受 bucket 或分页影响。")
    public TriagePage triage(@Valid @ParameterObject HistoryFilter f,
                             @RequestParam(required=false) Bucket bucket) {
        require(f.submissionId()==null, "单次提交请使用提交记录查询");
        require(f.startTime()==null || f.endTime()==null || f.startTime().isBefore(f.endTime()), "结束时间须晚于开始时间");
        var counts = new EnumMap<Bucket,Long>(Bucket.class);
        for (Bucket key : Bucket.values()) counts.put(key, 0L);
        for (var count : mapper.counts(f, f.studentId(), f.problemId())) counts.put(count.bucket(), count.amount());
        long total = bucket==null ? counts.values().stream().mapToLong(Long::longValue).sum() : counts.get(bucket);
        var items = mapper.items(f, f.studentId(), f.problemId(), bucket, f.offset(), f.pageSize());
        return new TriagePage(f.page(), f.pageSize(), total, items, counts);
    }
}
