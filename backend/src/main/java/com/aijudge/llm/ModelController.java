package com.aijudge.llm;

import com.aijudge.llm.ModelSettings.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/v1/model-settings")
@PreAuthorize("hasRole('TEACHER')")
public class ModelController {
    private final ModelSettings settings;
    private final JsonMapper json;

    public ModelController(ModelSettings settings, JsonMapper json) {
        this.settings=settings;
        this.json=json;
    }

    @GetMapping public View get() { return settings.view(); }
    @PutMapping public View save(@RequestBody Change input) { return settings.save(input); }

    @PostMapping("/reveal")
    public org.springframework.http.ResponseEntity<Map<String,String>> reveal(@RequestParam long revision) {
        return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(Map.of("apiKey",settings.reveal(revision)));
    }

    @PostMapping("/test")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void test(@RequestBody Change input) {
        var client=settings.client(input);
        try {
            var protocol=ChatProtocol.forEndpoint(input.baseUrl().strip(),input.model().strip());
            var result=client.chat(protocol.request(json,List.of(Map.of("role","user",
                    "content","Return only the JSON object {\"ok\":true}."))));
            if (result.status()!=200)
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,httpFailure(result.status()));
            String content=ChatProtocol.content(json,result.body());
            var probe=ChatProtocol.tree(json,content);
            if (!probe.isObject() || !probe.path("ok").isBoolean() || !probe.path("ok").asBoolean())
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"模型未按要求返回 {\"ok\":true}，请确认模型支持 JSON 指令");
        } catch (ChatProtocol.Incomplete e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,e.getMessage());
        } catch (java.net.http.HttpTimeoutException e) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT,"模型服务响应超时，请稍后重试或更换模型");
        } catch (java.io.IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"无法连接模型服务，请检查服务地址、证书及服务器网络");
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"连接失败或响应格式不兼容，请检查服务及 JSON 模式");
        }
    }

    private static String httpFailure(int status) {
        String detail=switch(status) {
            case 400,422 -> "请检查模型名称及 JSON 模式支持情况";
            case 401 -> "请检查 API Key 是否有效";
            case 402 -> "请检查模型账户余额或额度";
            case 403 -> "请检查模型访问权限";
            case 404 -> "请检查服务根地址及模型名称";
            case 429 -> "请求过于频繁或额度已用尽，请稍后重试或检查配额";
            default -> status>=500 ? "模型服务暂不可用，请稍后重试" : "请检查地址、密钥和模型权限";
        };
        return "模型服务返回 HTTP "+status+"，"+detail;
    }
}
