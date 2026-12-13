package com.aijudge.llm;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class ChatProtocolTest {
    private final JsonMapper json=JsonMapper.builder().build();

    @Test
    void onlyOfficialDeepSeekUsesAnExtension() {
        var messages=List.of(Map.of("role","user","content","JSON"));
        var flash=ChatProtocol.forEndpoint("https://api.deepseek.com/v1","deepseek-flash");
        var request=json.readTree(flash.request(json,messages));
        assertThat(request.path("thinking").path("type").asString()).isEqualTo("disabled");
        assertThat(request.path("temperature").asInt()).isZero();
        assertThat(request.path("response_format").path("type").asString()).isEqualTo("json_object");
        var gateway=ChatProtocol.forEndpoint("https://api.deepseek.com.example.org","deepseek-flash");
        assertThat(json.readTree(gateway.request(json,messages)).has("thinking")).isFalse();
        assertThat(ChatProtocol.forEndpoint("https://api.deepseek.com","other").disableThinking()).isFalse();
    }

    @Test
    void probeRequiresPositiveBooleanAndDoesNotExposeProviderErrors() throws Exception {
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var reply=new AtomicReference<>(new LlmClient.Response(200,envelope("{\"ok\":true}","stop")));
        server.createContext("/v1/chat/completions",exchange -> {
            exchange.getRequestBody().readAllBytes();
            var response=reply.get();
            byte[] body=response.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(response.status(),body.length);
            try (var out=exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        try {
            String base="http://127.0.0.1:"+server.getAddress().getPort()+"/v1";
            var settings=new ModelSettings(null,Path.of("unused")) {
                @Override public OpenAiCompatibleClient client(Change input) {
                    return new OpenAiCompatibleClient(base,"local-fixture-key");
                }
            };
            var controller=new ModelController(settings,json);
            var input=new ModelSettings.Change(1L,null,base,"fixture",null);
            controller.test(input);
            for (String content:List.of("{}", "{\"ok\":false}", "{\"ok\":\"true\"}", "   ",
                    "{\"ok\":true} {}", "{\"ok\":false,\"ok\":true}")) {
                reply.set(new LlmClient.Response(200,envelope(content,"stop")));
                assertThatThrownBy(() -> controller.test(input)).isInstanceOf(ResponseStatusException.class);
            }
            reply.set(new LlmClient.Response(200,envelope("{\"ok\":true}","length")));
            assertThatThrownBy(() -> controller.test(input)).hasMessageContaining("截断");
            reply.set(new LlmClient.Response(401,"private upstream message"));
            assertThatThrownBy(() -> controller.test(input)).hasMessageContaining("401")
                    .hasMessageContaining("API Key").hasMessageNotContaining("private upstream message");
        } finally {
            server.stop(0);
        }
    }

    private String envelope(String content,String finish) {
        return json.writeValueAsString(Map.of("choices",List.of(Map.of("finish_reason",finish,
                "message",Map.of("content",content,"reasoning_content","not the answer")))));
    }
}
