package com.ltigamestudios.mcbind.web;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ltigamestudios.mcbind.config.PluginConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 与网站 Worker 通信的 HTTP 客户端。
 *
 * <p>使用 JDK 内置 HttpClient + Gson（Paper 自带 gson 依赖）。
 * 实例是不可变的，可以被后台工作线程安全地共享；每次请求都会重新读取
 * 构造时传入的配置快照，因此热重载只需重建 ApiClient 即可。</p>
 */
public final class ApiClient {

    /** api-base 为空时的提示信息。 */
    static final String NOT_CONFIGURED = "api-base is not configured in plugins/LTISMPP/config.yml";

    private final PluginConfig config;
    private final HttpClient http;
    private final Gson gson = new Gson();

    public ApiClient(PluginConfig config) {
        this.config = config;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(config.getTimeoutMs()))
                .build();
    }

    /** 简单响应封装。 */
    public static final class ApiResponse {
        public final int status;
        public final JsonObject json; // 可能为 null
        public final String raw;

        public ApiResponse(int status, JsonObject json, String raw) {
            this.status = status;
            this.json = json;
            this.raw = raw;
        }

        /** HTTP 2xx 视为成功。 */
        public boolean ok() {
            return status >= 200 && status < 300;
        }

        /** 优先返回 Worker 的 error 字段，否则给出可读的兜底错误。 */
        public String errorMessage() {
            if (json != null) {
                JsonElement error = json.get("error");
                if (error != null && error.isJsonPrimitive()) {
                    return error.getAsString();
                }
            }
            if (status < 0) {
                return raw == null || raw.isBlank() ? "request failed" : raw;
            }
            return "HTTP " + status;
        }
    }

    /** 构建带服务令牌的请求头。 */
    private HttpRequest.Builder authedBuilder(String url) {
        return HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(config.getTimeoutMs()))
                .header("X-Server-Token", config.getServerToken())
                .header("Accept", "application/json");
    }

    private String baseUrl(String path) {
        String base = config.getApiBase();
        if (base.isEmpty()) {
            return null;
        }
        return base + path;
    }

    /** GET 请求。网络/协议异常不会抛出，而是返回 status=-1 的响应。 */
    public ApiResponse get(String path) {
        String url = baseUrl(path);
        if (url == null) {
            return new ApiResponse(-1, null, NOT_CONFIGURED);
        }
        try {
            HttpRequest req = authedBuilder(url).GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return toApiResponse(resp);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ApiResponse(-1, null, "request interrupted");
        } catch (Exception e) {
            return new ApiResponse(-1, null, describe(e));
        }
    }

    /** POST JSON 请求。网络/协议异常不会抛出，而是返回 status=-1 的响应。 */
    public ApiResponse post(String path, JsonObject body) {
        String url = baseUrl(path);
        if (url == null) {
            return new ApiResponse(-1, null, NOT_CONFIGURED);
        }
        try {
            HttpRequest req = authedBuilder(url)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return toApiResponse(resp);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ApiResponse(-1, null, "request interrupted");
        } catch (Exception e) {
            return new ApiResponse(-1, null, describe(e));
        }
    }

    private static String describe(Throwable e) {
        String message = e.getMessage();
        return message != null && !message.isBlank() ? message : e.toString();
    }

    private ApiResponse toApiResponse(HttpResponse<String> resp) {
        int status = resp.statusCode();
        String body = resp.body() == null ? "" : resp.body();
        JsonObject json = null;
        try {
            JsonElement parsed = gson.fromJson(body, JsonElement.class);
            if (parsed != null && parsed.isJsonObject()) {
                json = parsed.getAsJsonObject();
            }
        } catch (Exception ignored) {
            // 非 JSON 响应：保留状态码和原始文本
        }
        return new ApiResponse(status, json, body);
    }
}
