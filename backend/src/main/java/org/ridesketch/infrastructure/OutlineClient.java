package org.ridesketch.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.ridesketch.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** The optional local adapter accepts only text on stdin. No credentials in arguments or responses. */
@Component
public class OutlineClient {
    public record Design(String name, String city, Double km, String shape,
                         double[][] points, boolean mirror, Integer error) {}
    private final ObjectMapper mapper;
    private final String python, script;
    private final Semaphore slots = new Semaphore(2);
    private final Map<String,Design> cache = new LinkedHashMap<>(32, .75f, true);

    public OutlineClient(ObjectMapper mapper, @Value("${app.outline.python:}") String python,
                         @Value("${app.outline.script:}") String script) {
        this.mapper = mapper;
        this.python = python;
        this.script = script;
    }

    public boolean enabled() {
        return !script.isBlank() && !python.isBlank();
    }

    public Design design(String prompt) {
        if (!enabled()) throw new BusinessException("自定义图案需配置 DeepSeek 和 Python，请使用启动脚本或选择本地图案");
        synchronized (cache) {
            if (cache.containsKey(prompt)) return cache.get(prompt);
        }
        if (!slots.tryAcquire()) throw new BusinessException("有其他图案正在生成，请稍后重试");
        Process process = null;
        try {
            process = new ProcessBuilder(python, "-I", "-X", "utf8", script)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try (var input = process.getOutputStream()) {
                input.write(prompt.getBytes(StandardCharsets.UTF_8));
            }
            if (!process.waitFor(28, TimeUnit.SECONDS)) throw new BusinessException("DeepSeek 生成超时，请重试");
            Design d;
            try (var output = process.getInputStream()) {
                d = mapper.readValue(output.readNBytes(4096), Design.class);
            }
            if (d.error != null) throw new BusinessException(switch (d.error) {
                case 401 -> "请检查 DeepSeek 密钥";
                case 402 -> "DeepSeek 账户余额不足";
                case 429 -> "DeepSeek 请求过多，请稍后重试";
                default -> "DeepSeek 未返回有效轮廓，请稍后重试";
            });
            if (d.shape == null || d.shape.equals("unknown")) throw new BusinessException("请具体描述想骑的图案");
            synchronized (cache) {
                cache.put(prompt, d);
                if (cache.size()>64) cache.remove(cache.keySet().iterator().next());
            }
            return d;
        } catch (IOException e) {
            throw new BusinessException("图案服务未返回有效数据，请检查本机 Python 和网络");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException("图案生成已取消");
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
            slots.release();
        }
    }
}
