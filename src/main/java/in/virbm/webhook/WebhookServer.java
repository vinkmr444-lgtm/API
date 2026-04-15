package in.virbm.webhook;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

public class WebhookServer {
    private static final int PORT = Integer.parseInt(System.getenv().getOrDefault("PORT", "8000"));
    private static final Path LOG_FILE = Path.of(
        System.getenv().getOrDefault("WEBHOOK_FILE_PATH", "/var/log/webhook-events.ndjson")
    );

    public static void main(String[] args) throws IOException {
        Files.createDirectories(LOG_FILE.getParent());

        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/healthz", WebhookServer::handleHealth);
        server.createContext("/webhook", WebhookServer::handleWebhook);
        server.setExecutor(Executors.newFixedThreadPool(8));

        System.out.println("Webhook server started on port " + PORT);
        server.start();
    }

    private static void handleHealth(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"method_not_allowed\"}");
            return;
        }
        sendJson(exchange, 200, "{\"status\":\"ok\"}");
    }

    private static void handleWebhook(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"method_not_allowed\"}");
            return;
        }

        byte[] body = exchange.getRequestBody().readAllBytes();
        String bodyText = new String(body, StandardCharsets.UTF_8);

        String line = toNdjsonLine(buildRecord(exchange, bodyText));
        appendLocked(line + "\n");

        sendJson(exchange, 202, "{\"status\":\"accepted\"}");
    }

    private static Map<String, Object> buildRecord(HttpExchange exchange, String payload) {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("received_at", OffsetDateTime.now().toString());
        record.put("method", exchange.getRequestMethod());
        record.put("path", exchange.getRequestURI().getPath());
        record.put("query", exchange.getRequestURI().getQuery() == null ? "" : exchange.getRequestURI().getQuery());

        Map<String, String> headers = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : exchange.getRequestHeaders().entrySet()) {
            headers.put(entry.getKey(), String.join(",", entry.getValue()));
        }
        record.put("headers", headers);

        String clientIp = exchange.getRemoteAddress() == null ? "" : exchange.getRemoteAddress().getAddress().getHostAddress();
        record.put("client", clientIp);
        record.put("payload", payload);

        return record;
    }

    private static String toNdjsonLine(Map<String, Object> record) {
        StringBuilder sb = new StringBuilder("{");
        int i = 0;
        for (Map.Entry<String, Object> e : record.entrySet()) {
            if (i++ > 0) {
                sb.append(',');
            }
            sb.append('"').append(escapeJson(e.getKey())).append('"').append(':');
            appendJsonValue(sb, e.getValue());
        }
        sb.append('}');
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static void appendJsonValue(StringBuilder sb, Object value) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String s) {
            sb.append('"').append(escapeJson(s)).append('"');
        } else if (value instanceof Map<?, ?> m) {
            sb.append('{');
            int j = 0;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) m).entrySet()) {
                if (j++ > 0) {
                    sb.append(',');
                }
                sb.append('"').append(escapeJson(String.valueOf(entry.getKey()))).append('"').append(':');
                appendJsonValue(sb, entry.getValue());
            }
            sb.append('}');
        } else {
            sb.append('"').append(escapeJson(String.valueOf(value))).append('"');
        }
    }

    private static String escapeJson(String s) {
        return s
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t");
    }

    private static void appendLocked(String content) throws IOException {
        try (FileChannel channel = FileChannel.open(
            LOG_FILE,
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
            StandardOpenOption.APPEND
        )) {
            try (FileLock ignored = channel.lock()) {
                channel.write(ByteBuffer.wrap(content.getBytes(StandardCharsets.UTF_8)));
                channel.force(true);
            }
        }
    }

    private static void sendJson(HttpExchange exchange, int statusCode, String body) throws IOException {
        Headers responseHeaders = exchange.getResponseHeaders();
        responseHeaders.set("Content-Type", "application/json");

        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
