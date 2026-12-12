package com.aijudge.llm;

import com.aijudge.config.Settings;
import java.net.URI;
import java.util.Set;
import java.net.http.*;
import java.time.Duration;
import org.springframework.stereotype.Component;

@Component
public class OpenAiCompatibleClient implements LlmClient {
    private final Settings settings;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public OpenAiCompatibleClient(Settings settings) { this.settings=settings; }

    public Response complete(Request req) throws Exception {
        return chat(req.body());
    }

    public Response chat(String body) throws Exception {
        if (settings.apiKey().isBlank() || settings.model().isBlank() || settings.baseUrl().isBlank())
            throw new IllegalStateException("模型配置不完整");
        URI url = URI.create(settings.baseUrl().replaceAll("/+$","")+"/chat/completions");
        if (!"https".equals(url.getScheme()) && !Set.of("localhost","127.0.0.1","[::1]").contains(url.getHost()))
            throw new IllegalArgumentException("远程模型需要 HTTPS");
        var request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(60))
                .header("Authorization","Bearer "+settings.apiKey()).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var r = client.send(request,HttpResponse.BodyHandlers.ofString());
        return new Response(r.statusCode(),r.body());
    }
}
