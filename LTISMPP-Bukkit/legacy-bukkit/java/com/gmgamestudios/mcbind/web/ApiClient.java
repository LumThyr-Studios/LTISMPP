package com.gmgamestudios.mcbind.web;

import com.gmgamestudios.mcbind.config.PluginConfig;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 与网站 Worker 通信的 HTTP 客户端。
 *
 * 使用 JDK 内置 HttpClient + Gson（Paper 自带 gson 依赖）。
 */
public final class ApiClient {

    private final PluginConfig config;
    private final HttpClient http;
    private final Gson gson = new Gson();

    public ApiClient(PluginConfig config) {
        this.config = config;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(config.getTimeoutMs()))
                .build();
    }

    /** 简单响应封装 */
    public static final class ApiResponse {
        public final int status;
        public final JsonObject json; // 可能为 null
        public final String raw;

        public ApiResponse(int status, JsonObject json, String raw) {
            this.status = status;
            this.json = json;
            this.raw = raw;
        }

        public boolean ok() {
            return status >= 200 && status < 300;
        }

        public String errorMessage() {
            if (json != null && json.has("error")) {
                return json.get("error").getAsString();
            }
            return "HTTP " + status;
        }
    }

    /** 构建带服务令牌的请求头 */
    private HttpRequest.Builder authedBuilder(String url) {
        return HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(config.getTimeoutMs()))
                .header("X-Server-Token", config.getServerToken())
                .header("Accept", "application/json");
    }

    /** GET 请求 */
    public ApiResponse get(String path) {
        try {
            HttpRequest req = authedBuilder(config.getApiBase() + path).GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return toApiResponse(resp);
        } catch (Exception e) {
            return new ApiResponse(-1, null, e.getMessage());
        }
    }

    /** POST JSON 请求 */
    public ApiResponse post(String path, JsonObject body) {
        try {
            HttpRequest req = authedBuilder(config.getApiBase() + path)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return toApiResponse(resp);
        } catch (Exception e) {
            return new ApiResponse(-1, null, e.getMessage());
        }
    }

    private ApiResponse toApiResponse(HttpResponse<String> resp) {
        int status = resp.statusCode();
        String body = resp.body() == null ? "" : resp.body();
        JsonObject json = null;
        try {
            json = gson.fromJson(body, JsonObject.class);
        } catch (Exception ignored) {
            // 非 JSON 响应
        }
        return new ApiResponse(status, json, body);
    }
}