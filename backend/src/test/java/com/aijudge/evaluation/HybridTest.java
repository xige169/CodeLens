package com.aijudge.evaluation;

import com.aijudge.judge.JudgeExecutor.*;
import com.aijudge.llm.LlmClient.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class HybridTest {
    final Diagnosis engine = new Diagnosis(new Standards(JsonMapper.builder().build()));
    HybridTest() throws Exception {}
    final String code = "int i=0;";
    final Issue issue = new Issue("BOUNDARY_ERROR","OFF_BY_ONE",1,1,code,List.of(),"可能漏掉元素","检查下标",0.8);
    final Result pass = new Result("AC","","mock",new Scoring.Summary(1,1,1,1),List.of(new Trial(1,"AC","",0L,0L)));

    @Test
    void passingBoundaryCaseDoesNotConfirmSuspectedOmission() {
        var tags = engine.classify(code,pass,List.of(issue));
        assertThat(tags.getFirst().category()).isEqualTo("NO_ERROR");
        assertThat(tags.get(1).verificationStatus()).isEqualTo("POTENTIAL");
        assertThat(Scoring.score(pass.summary(),false,20,10).boundary()).isEqualByComparingTo("20.00");
    }

    @Test
    void rejectsFalseEvidenceAndOutOfRangePoints() {
        var bad = new Issue("BOUNDARY_ERROR","OFF_BY_ONE",1,1,code,List.of(1L),"原因","建议",0.9);
        assertThatThrownBy(() -> engine.classify(code,pass,List.of(bad))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Scoring.score(pass.summary(),false,21,10)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failingBoundaryCaseAloneCannotDiagnoseCause() {
        var wa = new Result("WA","","mock",new Scoring.Summary(1,1,0,1),List.of(new Trial(2,"WA","",0L,0L)));
        assertThat(engine.classify(code,wa,List.of()).getFirst().category()).isEqualTo("UNKNOWN_ERROR");
    }

    @Test
    void primaryDependsOnAffectedCasesThenOrderWithStyleAsAnAdditionalTag() {
        var run = new Result("WA","","mock",new Scoring.Summary(0,1,0,2),List.of(
                new Trial(9,"WA","",0L,0L),new Trial(2,"WA","",0L,0L),new Trial(4,"WA","",0L,0L)));
        var first = new Issue("LOGIC_ERROR","LOOP_ERROR",1,1,code,List.of(9L),"循环","检查次数",0.8);
        assertThat(engine.classify(code,run,List.of(first))).extracting(Diagnosis.Tag::category)
                .containsExactly("LOGIC_ERROR","UNKNOWN_ERROR");
        var many = new Issue("BOUNDARY_ERROR","OFF_BY_ONE",1,1,code,List.of(2L,4L),"下标","检查上下界",0.9);
        var style = new Issue("STYLE_ERROR","NAMING_ISSUE",1,1,code,List.of(),"命名","改名",0.7);
        var tags = engine.classify(code,run,List.of(style,first,many));
        assertThat(tags).extracting(Diagnosis.Tag::category).containsExactly("BOUNDARY_ERROR","LOGIC_ERROR","STYLE_ERROR");
        assertThat(tags).filteredOn(Diagnosis.Tag::isPrimary).hasSize(1);
        var tied = new Issue("BOUNDARY_ERROR","OFF_BY_ONE",1,1,code,List.of(2L),"下标","检查上下界",0.9);
        assertThat(engine.classify(code,run,List.of(tied,first)).getFirst().category()).isEqualTo("LOGIC_ERROR");
    }
}
