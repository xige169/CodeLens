package com.aijudge.evaluation;

import com.aijudge.judge.JudgeExecutor.*;
import com.aijudge.llm.LlmClient.Issue;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class Diagnosis {
    public record Location(int startLine, int endLine) {}
    public record Tag(String category, String subtype, boolean isPrimary, String source, Location location,
                      String reason, String suggestion, List<String> evidence, List<Long> caseIds,
                      Double confidence, String verificationStatus) {
        Tag primary() {
            return new Tag(category,subtype,true,source,location,reason,suggestion,evidence,caseIds,confidence,verificationStatus);
        }
    }

    private final Standards standards;
    public Diagnosis(Standards standards) { this.standards=standards; }
    private static final Map<String,String> LIMITS = Map.of("TLE","TIME_LIMIT_EXCEEDED",
            "MLE","MEMORY_LIMIT_EXCEEDED","OLE","OUTPUT_LIMIT_EXCEEDED");

    static void check(boolean valid) {
        if (!valid) throw new IllegalArgumentException("模型返回的评分或诊断证据无效");
    }

    public List<Tag> classify(String source, Result run, List<Issue> issues) {
        var lines = source.lines().toList();
        var failed = new LinkedHashMap<Long,String>();
        for (var t : run.cases()) if (!Set.of("AC","NOT_RUN").contains(t.verdict())) failed.put(t.caseId(),t.verdict());
        boolean ce = "CE".equals(run.verdict());
        var tags = new ArrayList<Tag>();
        for (var i : issues) {
            String category = i.category();
            var group = standards.categories.get(category);
            check(group!=null && group.subtypes().containsKey(i.subtype()) &&
                    !Set.of("UNKNOWN_ERROR","NO_ERROR").contains(category));
            check(i.confidence()!=null && i.confidence()>=0 && i.confidence()<=1);
            check(i.startLine()!=null && i.endLine()!=null && i.startLine()>=1 &&
                    i.startLine()<=i.endLine() && i.endLine()<=lines.size());
            check(i.excerpt()!=null && !i.excerpt().isBlank() &&
                    String.join("\n",lines.subList(i.startLine()-1,i.endLine())).contains(i.excerpt()));
            check(i.reason()!=null && !i.reason().isBlank() && i.suggestion()!=null && !i.suggestion().isBlank());
            check(i.caseIds()!=null && failed.keySet().containsAll(i.caseIds()) &&
                    new HashSet<>(i.caseIds()).size()==i.caseIds().size());
            boolean compile = category.equals("COMPILE_ERROR"), style = category.equals("STYLE_ERROR");
            check(!compile || ce);
            check(!style || i.caseIds().isEmpty());
            if (category.equals("PERFORMANCE_ERROR"))
                check(!i.caseIds().isEmpty() && i.caseIds().stream().allMatch(id -> i.subtype().equals(LIMITS.get(failed.get(id)))));
            if (category.equals("RUNTIME_ERROR"))
                check(!i.caseIds().isEmpty() && i.caseIds().stream().allMatch(id -> "RE".equals(failed.get(id))));
            var evidence = new ArrayList<String>();
            evidence.add(i.excerpt());
            if (compile) evidence.add(run.compileLog());
            for (long id : i.caseIds()) evidence.add("#"+id+" "+failed.get(id));
            boolean execution = compile || !i.caseIds().isEmpty();
            tags.add(new Tag(category,i.subtype(),false,execution?"HYBRID":"LLM",
                    new Location(i.startLine(),i.endLine()),i.reason(),i.suggestion(),evidence,i.caseIds(),
                    i.confidence(),execution || style ? "CONFIRMED":"POTENTIAL"));
        }
        if (ce && tags.stream().noneMatch(t -> t.category.equals("COMPILE_ERROR")))
            tags.add(rule("COMPILE_ERROR","OTHER_COMPILE_ERROR",List.of(),run.compileLog()));
        var remaining = new LinkedHashMap<String,List<Long>>();
        failed.forEach((id,verdict) -> {
            if (tags.stream().noneMatch(t -> t.caseIds.contains(id)))
                remaining.computeIfAbsent(verdict,k -> new ArrayList<>()).add(id);
        });
        remaining.forEach((v,ids) -> {
            if (LIMITS.containsKey(v)) tags.add(rule("PERFORMANCE_ERROR",LIMITS.get(v),ids,v));
            else if (v.equals("RE")) tags.add(rule("RUNTIME_ERROR","OTHER_RUNTIME_ERROR",ids,v));
            else tags.add(rule("UNKNOWN_ERROR","UNDETERMINED",ids,v));
        });
        if (tags.stream().noneMatch(t -> t.verificationStatus.equals("CONFIRMED")))
            tags.add(rule("NO_ERROR","NONE",List.of(),"AC"));
        var order = new ArrayList<>(failed.keySet());
        tags.sort(Comparator.comparingInt((Tag t) -> rank(t)).thenComparingInt(t -> -t.caseIds.size())
                .thenComparingInt(t -> t.caseIds.stream().mapToInt(order::indexOf).min().orElse(Integer.MAX_VALUE)));
        tags.set(0,tags.getFirst().primary());
        return tags;
    }

    private static int rank(Tag tag) {
        if (tag.verificationStatus.equals("POTENTIAL")) return 4;
        return switch (tag.category) {
            case "COMPILE_ERROR" -> 0;
            case "UNKNOWN_ERROR" -> 2;
            case "STYLE_ERROR","NO_ERROR" -> 3;
            default -> 1;
        };
    }

    private Tag rule(String category, String subtype, List<Long> ids, String evidence) {
        String reason = standards.categories.get(category).subtypes().get(subtype);
        return new Tag(category,subtype,false,"RULE",null,reason,advice(category),List.of(evidence),
                ids,null,"CONFIRMED");
    }

    static String advice(String category) {
        return switch (category) {
            case "COMPILE_ERROR" -> "从编译器报告的第一处错误开始，检查拼写、类型和语法。";
            case "RUNTIME_ERROR" -> "复查数组下标、除数和递归停止条件，定位异常终止的位置。";
            case "BOUNDARY_ERROR" -> "用最小输入和极值手算，对照循环上下界和变量的取值范围。";
            case "LOGIC_ERROR" -> "逐步跟踪样例中的分支与变量更新，定位第一处偏差。";
            case "IO_ERROR" -> "对照题意检查读取顺序、换行和额外输出。";
            case "PERFORMANCE_ERROR" -> "检查循环终止条件、内存分配和输出规模。";
            case "STYLE_ERROR" -> "明确变量含义，拆分密集表达式，移除冗余代码。";
            case "NO_ERROR" -> "现有测试全部通过，可再设计一组临界输入自测。";
            default -> "使用公开样例逐步核对中间结果，补充小规模反例。";
        };
    }
}
