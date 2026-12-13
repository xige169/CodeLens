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
            var result=client.chat(json.writeValueAsString(Map.of("model",input.model().strip(),"temperature",0,
                    "response_format",Map.of("type","json_object"),"messages",List.of(Map.of("role","user",
                    "content","Return only the JSON object {\"ok\":true}.")))));
            if (result.status()!=200)
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"模型服务返回 HTTP "+result.status()+"，请检查地址、密钥和模型权限");
            var content=json.readTree(result.body()).path("choices").path(0).path("message").path("content").asString();
            if (!json.readTree(content).isObject()) throw new IllegalArgumentException();
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"连接失败或响应格式不兼容，请检查服务及 JSON 模式");
        }
    }
}
