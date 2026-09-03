package org.ridesketch.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ridesketch.common.BusinessException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Component
@RequiredArgsConstructor
public class MapHttpClient {
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();

    /** Never include the upstream URL, token or user coordinates in client-facing errors. */
    public JsonNode get(URI uri, String source) {
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(12)).GET().build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() == 429)
                throw new BusinessException(source + "请求过于频繁，请稍后重试");
            if (response.statusCode() == 401 || response.statusCode() == 403)
                throw new BusinessException(source + "授权失败，请检查服务配置");
            if (response.statusCode() != 200)
                throw new BusinessException(source + "服务不可用，请稍后重试");
            var data = json.readTree(response.body());
            if (data == null || !data.isObject()) throw new BusinessException(source + "返回格式异常");
            return data;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(source + "请求已中断");
        } catch (IOException e) {
            throw new BusinessException(source + "连接失败或响应无效，请检查服务配置");
        }
    }
}
