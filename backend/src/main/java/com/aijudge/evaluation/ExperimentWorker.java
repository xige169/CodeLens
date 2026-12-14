package com.aijudge.evaluation;

import com.aijudge.evaluation.HybridEvaluator.*;
import com.aijudge.judge.*;
import com.aijudge.judge.JudgeExecutor.*;
import com.aijudge.llm.LlmClient.*;
import com.aijudge.llm.OpenAiCompatibleClient;
import com.aijudge.llm.ChatProtocol;
import com.aijudge.problem.Problem;
import com.aijudge.testcase.TestCase;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Local JSON-lines protocol. Never starts the web server or the teaching task queue. */
public final class ExperimentWorker {
    enum Strategy { TRADITIONAL, LLM_ONLY, RULE_LLM }
    enum Mode { REHEARSAL, RULES, ONLINE }
    record Evidence(boolean compileFailed, String compileLog, List<Trial> cases) {}
    record Job(String runId, String datasetSha256, int round, int attempt, long sampleId, Strategy strategy,
               Problem.Input problem, String reference, String source, List<TestCase> cases, Evidence evidence) {}
    record Prediction(String status, String callStatus, boolean simulated, Scoring.Scores scores,
                      List<Diagnosis.Tag> tags, Feedback feedback, long elapsedMs, String requestSha256) {}

    private final JsonMapper json = JsonMapper.builder().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();
    private final Standards standards;
    private final Diagnosis diagnosis;
    private final SourceEvaluator blind;
    private final HybridEvaluator hybrid;
    private final Mode mode;
    private final ChatProtocol protocol;
    private final String endpoint;
    private final JdbcTemplate audit;

    ExperimentWorker(Mode mode) throws IOException {
        this.mode = mode;
        standards = new Standards(json);
        diagnosis = new Diagnosis(standards);
        SourceEvaluator.Chat chat;
        if (mode == Mode.ONLINE) {
            if (!"ONLINE".equals(required("LLM_MODE"))) throw new IllegalArgumentException("需显式设置 LLM_MODE=ONLINE");
            String model = required("LLM_MODEL");
            String base = required("LLM_BASE_URL");
            protocol = ChatProtocol.forEndpoint(base,model);
            endpoint = Fixtures.hash(base);
            chat = new OpenAiCompatibleClient(base,required("LLM_API_KEY"))::chat;
            String db = required("EXPERIMENT_DB_URL");
            if (!db.startsWith("jdbc:mysql:")) throw new IllegalArgumentException("实验日志需要 MySQL");
            var source = new DriverManagerDataSource(db,required("EXPERIMENT_DB_USER"),required("EXPERIMENT_DB_PASSWORD"));
            new ResourceDatabasePopulator(new ClassPathResource("experiment.sql")).execute(source);
            audit = new JdbcTemplate(source);
        } else {
            protocol = new ChatProtocol(mode == Mode.REHEARSAL ? "protocol-fixture" : "none",false);
            endpoint = "";
            chat = this::fixture;
            audit = null;
        }
        blind = new SourceEvaluator(standards,json,chat,protocol);
        hybrid = new HybridEvaluator(standards,diagnosis,r -> chat.complete(r.body()),protocol,json);
    }

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("缺少环境变量 " + key);
        return value;
    }

    Map<String,Object> configuration() {
        var rules = new HashMap<>(standards.rubric());
        rules.put("categories",standards.categories);
        return Map.of("mode",mode, "model",protocol.model(), "disableThinking",protocol.disableThinking(), "endpointSha256",endpoint, "temperature",0,
                "standards",rules, "promptVersion",Standards.PROMPT, "hybridPromptSha256",Fixtures.hash(standards.prompt),
                "sourcePromptSha256",Fixtures.hash(blind.prompt));
    }

    // A protocol fixture only. Its outputs are explicitly excluded from scientific metrics.
    private Response fixture(String body) {
        var payload = json.readTree(json.readTree(body).path("messages").get(1).path("content").asString());
        boolean withEvidence = payload.has("cases");
        boolean ce = withEvidence && payload.path("verdict").asString().equals("CE");
        var response = new LinkedHashMap<String,Object>();
        var marks = new TreeMap<String, Mark>();
        if (!ce) Standards.METRICS.keySet().forEach(k -> marks.put(k,new Mark(0,"仅验证返回结构")));
        response.put("marks",marks);
        if (!withEvidence) {
            response.put("correctness",0);
            response.put("boundary",0);
        }
        response.put("issues",ce ? List.of(new Issue("COMPILE_ERROR","OTHER_COMPILE_ERROR",1,1,
                payload.path("source").asString().lines().findFirst().orElseThrow(), List.of(),
                "仅验证编译失败分支","仅供演练",0.0)) : List.of());
        response.put("feedback",new Feedback("协议演练，无实际教学评价",List.of(),List.of()));
        return new Response(200,json.writeValueAsString(Map.of("choices",List.of(
                Map.of("message",Map.of("content",json.writeValueAsString(response)))))));
    }

    Prediction evaluate(Job job) {
        long started = System.nanoTime();
        boolean traditional = job.strategy()==Strategy.TRADITIONAL;
        if (mode==Mode.RULES && !traditional) throw new IllegalArgumentException("纯规则模式不能请求模型");
        Outcome outcome;
        if (job.strategy()==Strategy.LLM_ONLY) {
            if (job.cases()!=null || job.evidence()!=null) throw new IllegalArgumentException("纯模型禁止使用执行证据");
            outcome = blind.evaluate(job.problem(),job.reference(),job.source());
        } else {
            Problem.Input p = job.problem();
            Problem problem = new Problem(0,0,p.title(),p.description(),p.difficulty(),p.inputSpec(),
                    p.outputSpec(),job.reference(),p.timeLimitMs(),p.memoryMb(),"PUBLISHED",1,null);
            var snapshot = new Snapshot(problem,job.cases());
            var facts = job.evidence();
            Result result = facts.compileFailed()
                    ? JudgeExecutor.noExecution(snapshot,"benchmark","CE",facts.compileLog())
                    : JudgeExecutor.compiled(snapshot,"benchmark",facts.cases());
            outcome = traditional
                    ? new Outcome(Scoring.score(result.summary(),facts.compileFailed(),null,null),null,
                                  diagnosis.classify(job.source(),result,List.of()),null)
                    : hybrid.evaluate(snapshot,job.source(),result);
        }
        Call call = outcome.call();
        if (audit!=null && call!=null) {
            audit.update("""
                INSERT INTO experiment_call
                (run_id,dataset_sha256,sample_id,strategy,round_no,attempt_no,model_name,status,elapsed_ms,request_body,response_body)
                VALUES (?,?,?,?,?,?,?,?,?,CONCAT('sha256:',?),CONCAT('sha256:',?))
                """,job.runId(),job.datasetSha256(),job.sampleId(),job.strategy().name(),job.round(),job.attempt(),
                    call.model(),call.status(),call.elapsedMs(),call.requestSha256(),call.responseSha256());
        }
        String status = traditional || outcome.review()!=null ? "COMPLETED"
                : job.strategy()==Strategy.LLM_ONLY ? "FAILED" : "PARTIAL";
        return new Prediction(status,traditional?"NOT_USED":call.status(),!traditional && mode==Mode.REHEARSAL,
                outcome.scores(),outcome.tags(),outcome.review()==null ? null : outcome.review().feedback(),
                (System.nanoTime()-started)/1_000_000,traditional ? null : call.requestSha256());
    }

    public static void run(String mode) {
        try (var input = new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
             var output = new PrintWriter(System.out,true,StandardCharsets.UTF_8)) {
            var worker = new ExperimentWorker(Mode.valueOf(mode));
            output.println(worker.json.writeValueAsString(worker.configuration()));
            for (String line; (line=input.readLine())!=null;) {
                var job = worker.json.readValue(line,Job.class);
                output.println(worker.json.writeValueAsString(worker.evaluate(job)));
            }
        } catch (Exception e) {
            throw new IllegalStateException("实验进程停止，检查配置和调用日志", e);
        }
    }
}
