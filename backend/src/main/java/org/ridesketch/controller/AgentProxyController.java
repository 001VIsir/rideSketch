package org.ridesketch.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.ridesketch.common.BusinessException;
import org.ridesketch.security.LoginPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.HashMap;
import java.util.Map;

/**
 * SSE 网关：接收前端对话请求，转发给 Python agent-service，并把事件流原样回传给前端。
 * 本类不包含任何 LLM 逻辑。
 */
@RestController
@RequestMapping("/api/v2/agent")
@RequiredArgsConstructor
public class AgentProxyController {

    private final ObjectMapper objectMapper;
    @Value("${app.agent.base-url}")
    private String agentBaseUrl;

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<StreamingResponseBody> chat(@RequestBody Map<String, String> req, Authentication authentication) {
        String message = req.get("message");
        if (message == null || message.isBlank()) {
            throw new BusinessException("消息不能为空");
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("message", message);
        if (message.length() > 1000) throw new BusinessException("消息过长");
        String session = req.get("session_id");
        if (session == null || session.isBlank()) session = UUID.randomUUID().toString();
        if (session.length() > 100) throw new BusinessException("会话标识过长");
        payload.put("session_id", session);
        payload.put("provider", "tianditu".equals(req.get("provider")) ? "tianditu" : "westlake");
        if (authentication != null && authentication.getPrincipal() instanceof LoginPrincipal lp) {
            Map<String, Object> user = new HashMap<>();
            user.put("id", lp.userId());
            user.put("username", lp.username());
            payload.put("user", user);
        }

        StreamingResponseBody body = outputStream -> {
            HttpURLConnection conn = null;
            try {
                String json = objectMapper.writeValueAsString(payload);
                URL url = URI.create(agentBaseUrl + "/chat/stream").toURL();
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(120000);
                conn.setRequestProperty("Content-Type", MediaType.APPLICATION_JSON_VALUE);
                conn.setRequestProperty("Accept", MediaType.TEXT_EVENT_STREAM_VALUE);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(json.getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
                int code = conn.getResponseCode();
                if (code != 200) {
                    String detail;
                    try (InputStream es = conn.getErrorStream()) {
                        detail = es == null ? "" : new String(es.readAllBytes(), StandardCharsets.UTF_8);
                    }
                    throw new BusinessException("agent-service 返回 HTTP " + code + " " + detail);
                }
                byte[] buffer = new byte[8192];
                int read;
                try (InputStream in = conn.getInputStream()) {
                    while ((read = in.read(buffer)) != -1) {
                        outputStream.write(buffer, 0, read);
                        outputStream.flush();
                    }
                }
            } catch (Exception e) {
                // 尝试把错误写成 SSE 事件，便于前端展示
                try {
                    String msg = "对话服务暂不可用，请启动 agent-service 或切换至快捷规划";
                    String event = "data: " + objectMapper.writeValueAsString(
                            Map.of("type", "error", "content", msg)) + "\n\n";
                    outputStream.write(event.getBytes(StandardCharsets.UTF_8));
                    outputStream.flush();
                } catch (Exception ignored) {
                    // 客户端可能已断开
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        };
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "event-stream"))
                .header("Cache-Control", "no-cache")
                .header("X-Accel-Buffering", "no")
                .body(body);
    }
}
