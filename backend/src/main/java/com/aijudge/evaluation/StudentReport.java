package com.aijudge.evaluation;

import com.aijudge.evaluation.Diagnosis.Tag;
import com.aijudge.llm.LlmClient.Feedback;
import com.aijudge.submission.Records.*;
import com.aijudge.user.User;
import java.util.*;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.stereotype.Component;

@Component
public class StudentReport {
    private final Standards standards;
    private final JsonMapper json;
    public StudentReport(Standards standards, JsonMapper json) {
        this.standards=standards;
        this.json=json;
    }

    // Online free text may repeat private prompts. The student view uses only verified fields.
    private boolean restricted(User user, Entry entry) {
        return !user.teacher() && entry.llmMode().equals("ONLINE");
    }

    public List<Tag> tags(User user, Entry e, List<Tag> tags) {
        if (!restricted(user,e)) return tags;
        var rules = standards.edition(e.ruleVersion());
        return tags.stream().map(t -> {
            var group = rules == null ? null : rules.categories().get(t.category());
            String reason = group == null ? t.subtype() : group.subtypes().getOrDefault(t.subtype(),t.subtype());
            String location=t.location()==null?"":"第 "+t.location().startLine()+" 行附近：";
            var evidence=new ArrayList<String>();
            if (t.location()!=null) evidence.add(t.evidence().getFirst());
            if (!t.caseIds().isEmpty()) evidence.add("关联失败用例 "+t.caseIds());
            if (t.category().equals("COMPILE_ERROR")) evidence.add("编译器报告错误，请查看编译日志。");
            return new Tag(t.category(),t.subtype(),t.isPrimary(),t.source(),t.location(),location+reason,
                    group == null ? "请结合原始诊断编码复核。" : suggestion(t),evidence,t.caseIds(),t.confidence(),t.verificationStatus());
        }).toList();
    }

    public List<Dimension> dimensions(User user, Entry e, List<Dimension> dims) {
        if (!restricted(user,e)) return dims;
        return dims.stream().map(d -> switch (d.dimension()) {
            case "logic","quality" -> new Dimension(d.dimension(),d.score(),d.maximum(),
                    d.score()==null?"未评分":breakdown(d,standards.edition(e.ruleVersion())));
            default -> d;
        }).toList();
    }

    public Feedback feedback(User user, Entry e, List<Tag> tags, Feedback feedback) {
        if (!restricted(user,e)) return feedback;
        return new Feedback(tags.getFirst().reason(),List.of(),tags.stream().map(Tag::suggestion).distinct().toList());
    }

    private String breakdown(Dimension dimension, Standards.Edition rules) {
        var scores=json.readTree(dimension.basis());
        var parts=new ArrayList<String>();
        for (String key : scores.propertyNames()) {
            var metric=rules == null ? null : rules.metrics().get(key);
            if (metric == null) {
                parts.add(key+" "+scores.path(key).path("points").asInt());
                continue;
            }
            parts.add(metric.title()+" "+scores.path(key).path("points").asInt()+"/"+metric.max());
        }
        return String.join("，",parts);
    }

    private static String suggestion(Tag tag) {
        return switch (tag.subtype()) {
            case "OFF_BY_ONE" -> "手算单元素输入，列出第一次与最后一次迭代的下标，核对 < 和 <=。";
            case "NUMERIC_OVERFLOW" -> "估算中间结果的最大绝对值，在运算前选择足够宽的整数类型。";
            case "ZERO_CASE_OMISSION" -> "代入零值，检查提前返回、除法和条件分支。";
            case "MIN_CASE_OMISSION" -> "用允许的最小规模检查初始化和循环是否至少执行了必要的步骤。";
            case "MAX_CASE_OMISSION" -> "核对最大合法输入下的数组容量和计数器范围。";
            case "UNDECLARED_IDENTIFIER" -> "核对标识符的声明位置、命名空间和拼写是否一致。";
            case "DIVISION_BY_ZERO" -> "追踪除数的来源，在运算前处理可能为零的情形。";
            case "ARRAY_OUT_OF_BOUNDS" -> "比较数组长度和每个访问下标，确保下标从零到长度减一。";
            case "TIME_LIMIT_EXCEEDED" -> "确认每个循环都能终止，再估算最大输入下的迭代次数。";
            case "MEMORY_LIMIT_EXCEEDED" -> "估算数组和递归栈的空间，检查重复分配和释放。";
            case "OUTPUT_LIMIT_EXCEEDED" -> "检查输出语句所在循环的退出条件，删除调试输出。";
            case "NAMING_ISSUE" -> "给变量起能说明用途和单位的名称，例如用 count 表示计数。";
            default -> Diagnosis.advice(tag.category());
        };
    }
}
