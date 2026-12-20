package com.ltigamestudios.mcbind.support;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 测试用的本机模拟 Worker HTTP 服务（JDK 自带 com.sun.net.httpserver）。
 *
 * <p>每个测试用 {@link #enqueue(int, String)} 预置一个应答；服务端会按到达顺序
 * 记录请求，测试再用 {@link #takeRequest()} 断言方法、路径、请求头与请求体。</p>
 */
public final class TestApiServer implements AutoCloseable {

    public record RecordedRequest(String method, String path, String query,
                                  Map<String, String> headers, String body) {
        /** header 名称大小写不敏感。 */
        public String header(String name) {
            return headers.get(name.toLowerCase(Locale.ROOT));
        }
    }

    private record Reply(int status, String body) {
    }

    private final HttpServer server;
    private final BlockingQueue<Reply> replies = new LinkedBlockingQueue<>();
    private final BlockingQueue<RecordedRequest> requests = new LinkedBlockingQueue<>();

    public TestApiServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.server.createContext("/", this::handle);
        this.server.start();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Headers rawHeaders = exchange.getRequestHeaders();
            Map<String, String> headers = new TreeMap<>();
            rawHeaders.forEach((key, values) -> headers.put(key.toLowerCase(Locale.ROOT), String.join(", ", values)));

            String path = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getRawQuery();
            requests.add(new RecordedRequest(exchange.getRequestMethod(), path, query,
                    Collections.unmodifiableMap(headers), body));

            Reply reply = replies.poll();
            if (reply == null) {
                reply = new Reply(500, "{\"error\":\"no reply enqueued in test\"}");
            }
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            if (bytes.length == 0) {
                exchange.sendResponseHeaders(reply.status(), -1);
            } else {
                exchange.sendResponseHeaders(reply.status(), bytes.length);
            }
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }

    /** 预置一个按顺序消费的应答。 */
    public void enqueue(int status, String body) {
        replies.add(new Reply(status, body));
    }

    /** 取出最早记录但尚未被断言的请求；没有时返回 null。 */
    public RecordedRequest takeRequest() {
        return requests.poll();
    }

    /** 取出最早记录的请求；超时则让测试失败。 */
    public RecordedRequest awaitRequest() throws InterruptedException {
        RecordedRequest request = requests.poll(3, TimeUnit.SECONDS);
        if (request == null) {
            throw new AssertionError("TestApiServer did not receive a request within 3 seconds");
        }
        return request;
    }

    /** 形如 http://127.0.0.1:PORT，不带末尾斜杠。 */
    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
