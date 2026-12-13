package com.aijudge;

import com.aijudge.config.Settings;
import com.aijudge.llm.ModelSettings;
import com.aijudge.config.Settings.*;
import com.aijudge.judge.Fixtures;
import com.aijudge.problem.*;
import com.aijudge.submission.*;
import com.aijudge.submission.Records.*;
import com.aijudge.user.User;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class IntegrationContractTest {
    @Test
    void pollingKeepsPendingPartialAndValidZeroDistinct() {
        var db=mock(Records.class);
        var history=new HistoryController(db,null,null);
        var user=new User(3,"student",null,"STUDENT",true);
        when(db.entry(1)).thenReturn(round(1,"EVALUATING","MOCK","ONLINE",null));
        var pending=history.integration(user,1);
        assertThat(pending.simulated()).isTrue();
        assertThat(pending.scores().boundary()).isNull();
        assertThat(pending.primaryError()).isNull();
        verify(db,never()).dimensions(1);
        verify(db,never()).primaryError(1);

        when(db.entry(2)).thenReturn(round(2,"PARTIAL","DOCKER","MOCK",null));
        when(db.dimensions(2)).thenReturn(List.of(new Dimension("boundary",BigDecimal.ZERO,20,"0/2")));
        when(db.primaryError(2)).thenReturn(new ErrorCode("UNKNOWN_ERROR","UNDETERMINED"));
        var partial=history.integration(user,2);
        assertThat(partial.simulated()).isTrue();
        assertThat(partial.scores().boundary()).isEqualByComparingTo("0");
        assertThat(partial.scores().logic()).isNull();
        assertThat(partial.scoreValid()).isFalse();
        assertThat(partial.totalScore()).isNull();
        assertThat(partial.diagnosticValid()).isFalse();
        assertThat(partial.primaryError().category()).isEqualTo("UNKNOWN_ERROR");

        when(db.entry(3)).thenReturn(round(3,"COMPLETED","DOCKER","ONLINE",BigDecimal.ZERO));
        var complete=history.integration(user,3);
        assertThat(complete.simulated()).isFalse();
        assertThat(complete.scoreValid()).isTrue();
        assertThat(complete.totalScore()).isEqualByComparingTo("0");
    }

    private Entry round(long id, String status, String judge, String llm, BigDecimal total) {
        return new Entry(id,2,3,4,5,6L,"RULE_LLM",status,judge,llm,total!=null,total,
                status.equals("COMPLETED"),"1.0","1.0",null,null,null,"WA","求和","student");
    }

    @Test
    void compileFailureExampleIsOnlyOfferedInTheOfflineDemo() throws Exception {
        var db=mock(ProblemMapper.class);
        var fixtures=new Fixtures(JsonMapper.builder().build());
        when(db.find(1,false)).thenReturn(new Problem(1,1,"sum","sum","EASY","in","out","answer",
                2000,256,"PUBLISHED",2,"SUM"));
        for (var judge : JudgeMode.values()) for (var llm : LlmMode.values()) {
            var settings=new Settings(null,null,true,judge,null);
            var models=mock(ModelSettings.class);
            when(models.view()).thenReturn(new ModelSettings.View(0,llm,"","",false));
            var examples=new ProblemController(db,fixtures,settings,models).options(1).examples();
            assertThat(examples.stream().anyMatch(e -> e.kind().equals("CE")))
                    .isEqualTo(judge==JudgeMode.MOCK && llm==LlmMode.MOCK);
            if (judge==JudgeMode.DOCKER) assertThat(examples).isEmpty();
        }
    }
}
