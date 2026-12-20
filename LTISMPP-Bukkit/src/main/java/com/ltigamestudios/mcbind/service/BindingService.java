package com.ltigamestudios.mcbind.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ltigamestudios.mcbind.web.ApiClient;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 绑定业务逻辑封装。
 *
 * <p>注意：离线服的 UUID 由玩家名派生，服务器端（Worker）会用同样的算法
 * 重算并校验，因此这里只需把 name + uuid + code 原样提交即可。</p>
 */
public final class BindingService {

    private final ApiClient client;

    public BindingService(ApiClient client) {
        this.client = client;
    }

    /** 绑定：提交 name + uuid + code，返回是否成功及提示信息。 */
    public Result bind(String name, String uuid, String code) {
        JsonObject body = new JsonObject();
        body.addProperty("name", name);
        body.addProperty("uuid", uuid);
        body.addProperty("code", code);

        ApiClient.ApiResponse resp = client.post("/api/mc/bind", body);
        if (resp.ok()) {
            String site = stringValue(resp.json, "siteUsername", "your site account");
            return Result.success("Successfully bound to site account: " + site);
        }
        return Result.fail(resp.errorMessage());
    }

    /** 查询某个玩家的绑定状态（用于进服校验）。 */
    public StatusResult status(String name, String uuid) {
        String path = "/api/mc/status?name=" + enc(name) + "&uuid=" + enc(uuid);
        ApiClient.ApiResponse resp = client.get(path);
        if (resp.ok() && resp.json != null) {
            boolean bound = booleanValue(resp.json, "bound", false);
            String role = stringValue(resp.json, "role", "Member");
            String status = stringValue(resp.json, "status", "active");
            boolean uuidMatch = booleanValue(resp.json, "uuidMatch", true);
            String siteUser = stringValue(resp.json, "username", null);
            return new StatusResult(true, bound, role, status, uuidMatch, siteUser, null);
        }
        return new StatusResult(false, false, null, null, false, null, resp.errorMessage());
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String stringValue(JsonObject json, String key, String fallback) {
        if (json == null) {
            return fallback;
        }
        JsonElement value = json.get(key);
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()) {
            return fallback;
        }
        return value.getAsString();
    }

    private static boolean booleanValue(JsonObject json, String key, boolean fallback) {
        if (json == null) {
            return fallback;
        }
        JsonElement value = json.get(key);
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return value.getAsBoolean();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    /** 绑定结果。 */
    public static final class Result {
        public final boolean success;
        public final String message;

        private Result(boolean success, String message) {
            this.success = success;
            this.message = message;
        }

        public static Result success(String msg) {
            return new Result(true, msg);
        }

        public static Result fail(String msg) {
            return new Result(false, msg);
        }
    }

    /** 状态查询结果。 */
    public static final class StatusResult {
        public final boolean reachable;   // 是否成功联系到服务器
        public final boolean bound;       // 是否已绑定
        public final String role;
        public final String status;
        public final boolean uuidMatch;   // UUID 是否匹配
        public final String siteUser;
        public final String error;

        public StatusResult(boolean reachable, boolean bound, String role, String status,
                            boolean uuidMatch, String siteUser, String error) {
            this.reachable = reachable;
            this.bound = bound;
            this.role = role;
            this.status = status;
            this.uuidMatch = uuidMatch;
            this.siteUser = siteUser;
            this.error = error;
        }
    }
}
