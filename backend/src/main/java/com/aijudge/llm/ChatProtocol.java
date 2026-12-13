package com.aijudge.llm;

import java.net.URI;
import java.util.*;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Use identical generation options in the probe, teaching queue and offline experiment worker. */
public record ChatProtocol(String model, boolean disableThinking) {
    public static ChatProtocol forEndpoint(String baseUrl, String model) {
        boolean official = "api.deepseek.com".equalsIgnoreCase(URI.create(baseUrl).getHost());
        return new ChatProtocol(model, official && Set.of("deepseek-flash","deepseek-pro").contains(model));
    }

    public String request(JsonMapper json, List<Map<String,String>> messages) {
        var body = new LinkedHashMap<String,Object>();
        body.put("model",model);
        body.put("temperature",0);
        // DeepSeek thinking mode ignores temperature. Do not send extensions to compatible servers.
        if (disableThinking) body.put("thinking",Map.of("type","disabled"));
        body.put("response_format",Map.of("type","json_object"));
        body.put("messages",messages);
        return json.writeValueAsString(body);
    }

    static JsonNode tree(JsonMapper json, String raw) {
        return json.readerFor(JsonNode.class).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY).readValue(raw);
    }

    static final class Incomplete extends IllegalArgumentException {
        Incomplete(String message) { super(message); }
    }

    public static String content(JsonMapper json, String raw) {
        var choice=tree(json,raw).path("choices").path(0);
        // Some compatible gateways omit finish_reason. An explicit non-stop is never a full grade.
        if (choice.has("finish_reason")) {
            var finish=choice.path("finish_reason");
            if ("length".equals(finish.asString()))
                throw new Incomplete("模型输出被截断，请检查输出长度限制或更换模型");
            if (!"stop".equals(finish.asString()))
                throw new Incomplete("模型未正常完成输出，请检查内容过滤或模型兼容性");
        }
        var message=choice.path("message");
        if (message.hasNonNull("refusal"))
            throw new Incomplete("模型拒绝回答，请检查模型及服务策略");
        var content=message.path("content");
        if (!content.isString() || content.asString().isBlank())
            throw new Incomplete("模型未返回有效正文，请确认支持 JSON 模式后重试");
        return content.asString();
    }
}
