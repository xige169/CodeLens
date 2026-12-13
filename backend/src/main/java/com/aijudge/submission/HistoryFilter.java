package com.aijudge.submission;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME;

public record HistoryFilter(Long problemId, Long studentId, Long submissionId, String strategy, String status,
                            String verdict, String errorCategory, Boolean scoreValid,
                            @Size(max=200) String problemTitle, @Size(max=64) String studentName,
                            @DateTimeFormat(iso=DATE_TIME) LocalDateTime startTime,
                            @DateTimeFormat(iso=DATE_TIME) LocalDateTime endTime,
                            @Min(1) @Max(1000000) Integer page, @Min(1) @Max(100) Integer pageSize) {
    public HistoryFilter {
        if (page==null) page=1;
        if (pageSize==null) pageSize=20;
    }
    int offset() { return (page-1)*pageSize; }
}
