package com.aijudge.evaluation;

import com.aijudge.common.Id;
import com.aijudge.config.Settings;
import com.aijudge.llm.ModelSettings;
import com.aijudge.llm.ChatProtocol;
import com.aijudge.judge.*;
import com.aijudge.judge.JudgeExecutor.*;
import com.aijudge.llm.LlmClient.Mark;
import com.aijudge.submission.Records;
import java.util.*;
import org.slf4j.*;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Component
public class EvaluationWorker {
    private static final Logger log = LoggerFactory.getLogger(EvaluationWorker.class);
    private final Records db;
    private final JsonMapper json;
    private final JudgeExecutor judge;
    private final Standards standards;
    private final Diagnosis diagnosis;
    private final com.aijudge.llm.MockLlmClient mockModel;
    private final TransactionTemplate tx;
    private final ModelSettings models;
    private final Settings settings;
    private volatile boolean ready;
    // Only the fixed-delay worker touches this ID. Preserve it across a DB outage,
    // even if the connection dropped before the claim/commit acknowledgement.
    private Long unresolved;

    public EvaluationWorker(Records db, JsonMapper json, DockerJudgeExecutor docker, MockJudgeExecutor mock,
                            Settings settings, ModelSettings models, Standards standards, Diagnosis diagnosis,
                            com.aijudge.llm.MockLlmClient mockModel, TransactionTemplate tx) {
        this.db=db;
        this.json=json;
        this.judge=settings.judgeMode()==Settings.JudgeMode.MOCK ? mock : docker;
        this.settings=settings;
        this.models=models;
        this.standards=standards;
        this.diagnosis=diagnosis;
        this.mockModel=mockModel;
        this.tx=tx;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        db.interrupted();
        ready=true;
    }

    @Scheduled(fixedDelay=300)
    public void processNext() {
        if (!ready) return;
        if (unresolved!=null) {
            // Never replay a possibly billed call. A rolled-back claim is still PENDING;
            // a committed report is already terminal. finish only matches active rows.
            db.finish(unresolved,"FAILED",null,false,"评测处理被中断，请核对结果后重试");
            unresolved=null;
        }
        Long id=db.next();
        if (id==null) return;
        unresolved=id;
        if (db.claim(id)!=0) processClaimed(id);
        unresolved=null;
    }

    private void processClaimed(long id) {
        try {
            var e=db.entry(id);
            var submission=db.submission(e.submissionId());
            var snapshot=json.readValue(submission.snapshot(),Snapshot.class);
            var model=models.view();
            if (!e.llmMode().equals(model.mode().name()) ||
                    e.judgeId()==null && !e.judgeMode().equals(settings.judgeMode().name()) ||
                    !e.ruleVersion().equals(Standards.VERSION) || !e.promptVersion().equals(Standards.PROMPT)) {
                db.finish(id,"FAILED",null,false,"任务配置已变更，请重新提交");
                return;
            }
            Result result;
            if (e.judgeId()==null) {
                result=execute(id,snapshot,submission.sourceCode());
                tx.executeWithoutResult(t -> {
                    Id key=new Id();
                    db.saveJudge(key,e.submissionId(),e.judgeMode(),result,json.writeValueAsString(result.summary()));
                    for (var trial : result.cases()) db.saveTrial(key.id,trial);
                    db.attach(id,key.id);
                });
            } else {
                var j=db.judge(e.judgeId());
                result=new Result(j.verdict(),j.compileLog(),j.environment(),
                        json.readValue(j.summary(),Scoring.Summary.class),db.trials(j.id()));
            }
            if ("SYSTEM_ERROR".equals(result.verdict())) {
                db.finish(id,"FAILED",null,false,result.compileLog());
                return;
            }
            boolean online=model.mode()==Settings.LlmMode.ONLINE;
            var evaluator=new HybridEvaluator(standards,diagnosis,online ? request -> models.client(null).complete(request) : mockModel,
                    online ? ChatProtocol.forEndpoint(model.baseUrl(),model.model()) : new ChatProtocol("mock-v1",false),json);
            var out=evaluator.evaluate(snapshot,submission.sourceCode(),result);
            tx.executeWithoutResult(t -> save(id,result,out));
        } catch (RuntimeException ex) {
            log.error("评测 {} 处理失败，异常类型 {}",id,ex.getClass().getName());
            db.finish(id,"FAILED",null,false,"评测处理失败");
        }
    }

    private Result execute(long id, Snapshot snapshot, String source) {
        try {
            return judge.execute(snapshot,source,() -> db.running(id));
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            log.warn("判题 {} 失败，异常类型 {}",id,ex.getClass().getName());
            return JudgeExecutor.noExecution(snapshot,settings.judgeMode().name(),"SYSTEM_ERROR","判题环境不可用，请检查容器和镜像");
        }
    }

    private void save(long id, Result result, HybridEvaluator.Outcome out) {
        var s=out.scores();
        var counts=result.summary();
        boolean ce=result.verdict().equals("CE");
        db.dimension(id,"correctness",s.correctness(),50,ce?"编译失败":counts.normalPassed()+"/"+counts.normalTotal());
        db.dimension(id,"boundary",s.boundary(),20,ce?"编译失败":counts.boundaryPassed()+"/"+counts.boundaryTotal());
        for (String group : List.of("logic","quality")) {
            Map<String,Mark> marks=new TreeMap<>();
            if (out.review()!=null) out.review().marks().forEach((name,mark) -> {
                if (Standards.METRICS.get(name).dimension().equals(group)) marks.put(name,mark);
            });
            boolean logic=group.equals("logic");
            db.dimension(id,group,logic?s.logic():s.quality(),logic?20:10,json.writeValueAsString(marks));
        }
        for (var tag : out.tags())
            db.error(id,tag.category(),tag.subtype(),tag.isPrimary(),tag.verificationStatus(),json.writeValueAsString(tag));
        db.logCall(id,Standards.PROMPT,out.call());
        if (out.review()!=null) db.feedback(id,json.writeValueAsString(out.review().feedback()));
        boolean complete=out.review()!=null;
        db.finish(id,complete?"COMPLETED":"PARTIAL",s.total(),complete,complete?null:
                "模型反馈不可用，已保留规则结果 ("+out.call().status()+")");
    }
}
