package com.aijudge.problem;

import com.aijudge.common.Id;
import com.aijudge.testcase.TestCase;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ProblemMapper {
    List<PracticeController.Exercise> practice(long studentId);
    void bookmark(long studentId, long problemId);
    void unbookmark(long studentId, long problemId);
    Problem find(long id, boolean lock);
    List<Problem> list(boolean teacher, String title, String status, int offset, int limit);
    long count(boolean teacher, String title, String status);
    Long fixture(String code);
    void create(Id key, long teacherId, Problem.Input p, String fixtureCode);
    void edit(long id, Problem.Input p);
    void reference(long id, String code);
    void status(long id, String status);
    void revise(long id);
    TestCase findCase(long id);
    List<TestCase> cases(long problemId, String kind, Boolean visible);
    void addCase(Id key, long problemId, TestCase.Input c);
    void editCase(long id, TestCase.Input c);
    void removeCase(long id);
    void clearCases(long problemId);
}
