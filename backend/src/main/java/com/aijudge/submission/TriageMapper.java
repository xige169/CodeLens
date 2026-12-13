package com.aijudge.submission;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TriageMapper {
    enum Bucket { HELP, REVIEW, ACTIVE, PASSED }
    record Count(Bucket bucket, long amount) {}

    List<Count> counts(HistoryFilter f, Long student, Long problem);
    List<Records.Item> items(HistoryFilter f, Long student, Long problem, Bucket bucket, int offset, int limit);
}
