import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Main {
    private static final int PORT = 8080;
    private static final Path WEB_ROOT = Paths.get("web");

    private static final List<Furniture> STORE = new ArrayList<>();
    private static final AtomicInteger ID_GEN = new AtomicInteger(1);

    public static void main(String[] args) throws IOException {
        seedData();

        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/api/furniture", new FurnitureHandler());
        server.createContext("/", new StaticHandler());
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();

        System.out.println("Furniture system started at http://localhost:" + PORT);
    }

    private static void seedData() {
        STORE.add(new Furniture(ID_GEN.getAndIncrement(), "木质书桌", "桌子", 699.0, 5, LocalDateTime.now()));
        STORE.add(new Furniture(ID_GEN.getAndIncrement(), "布艺沙发", "沙发", 2399.0, 2, LocalDateTime.now()));
        STORE.add(new Furniture(ID_GEN.getAndIncrement(), "橡木餐椅", "椅子", 259.0, 12, LocalDateTime.now()));
    }

    private static Map<String, String> parseQueryParams(URI uri) {
        Map<String, String> params = new HashMap<>();
        String query = uri.getQuery();
        if (query != null) {
            for (String pair : query.split("&")) {
                int idx = pair.indexOf("=");
                if (idx > 0) {
                    String key = pair.substring(0, idx);
                    String value = pair.substring(idx + 1);
                    try {
                        params.put(key, java.net.URLDecoder.decode(value, "UTF-8"));
                    } catch (java.io.UnsupportedEncodingException e) {
                        params.put(key, value);
                    }
                }
            }
        }
        return params;
    }

    private static List<String> getAllCategories() {
        java.util.Set<String> categories = new java.util.HashSet<>();
        synchronized (STORE) {
            for (Furniture item : STORE) {
                categories.add(item.category);
            }
        }
        List<String> result = new ArrayList<>(categories);
        java.util.Collections.sort(result);
        return result;
    }

    static class FurnitureHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                addCors(exchange);
                if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(204, -1);
                    return;
                }

                URI uri = exchange.getRequestURI();
                String path = uri.getPath();
                String method = exchange.getRequestMethod().toUpperCase();

                if ("/api/furniture/categories".equals(path) && "GET".equals(method)) {
                    handleGetCategories(exchange);
                    return;
                }

                if ("/api/furniture".equals(path)) {
                    if ("GET".equals(method)) {
                        handleList(exchange);
                        return;
                    } else if ("POST".equals(method)) {
                        handleCreate(exchange);
                        return;
                    }
                }

                if (path.startsWith("/api/furniture/")) {
                    String idPart = path.substring("/api/furniture/".length());
                    Integer id = tryParseInt(idPart);
                    if (id == null) {
                        sendJson(exchange, 400, "{\"error\":\"invalid id\"}");
                        return;
                    }
                    if ("PUT".equals(method)) {
                        handleUpdate(exchange, id);
                        return;
                    } else if ("DELETE".equals(method)) {
                        handleDelete(exchange, id);
                        return;
                    }
                }

                sendJson(exchange, 404, "{\"error\":\"not found\"}");
            } catch (Exception e) {
                sendJson(exchange, 500, "{\"error\":\"server error\"}");
            } finally {
                exchange.close();
            }
        }

        private void handleList(HttpExchange exchange) throws IOException {
            URI uri = exchange.getRequestURI();
            Map<String, String> params = parseQueryParams(uri);
            String searchKeyword = params.get("search");
            String categoryFilter = params.get("category");

            List<Furniture> snapshot;
            synchronized (STORE) {
                snapshot = new ArrayList<>(STORE);
            }

            List<Furniture> filtered = new ArrayList<>();
            for (Furniture item : snapshot) {
                boolean matches = true;
                if (searchKeyword != null && !searchKeyword.isEmpty()) {
                    String keyword = searchKeyword.toLowerCase();
                    if (!item.name.toLowerCase().contains(keyword) && !item.category.toLowerCase().contains(keyword)) {
                        matches = false;
                    }
                }
                if (categoryFilter != null && !categoryFilter.isEmpty()) {
                    if (!item.category.equals(categoryFilter)) {
                        matches = false;
                    }
                }
                if (matches) {
                    filtered.add(item);
                }
            }

            filtered.sort(Comparator.comparingInt(a -> a.id));

            StringBuilder sb = new StringBuilder();
            sb.append("[");
            for (int i = 0; i < filtered.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append(filtered.get(i).toJson());
            }
            sb.append("]");
            sendJson(exchange, 200, sb.toString());
        }

        private void handleGetCategories(HttpExchange exchange) throws IOException {
            List<String> categories = getAllCategories();
            StringBuilder sb = new StringBuilder();
            sb.append("[");
            for (int i = 0; i < categories.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append("\"").append(escape(categories.get(i))).append("\"");
            }
            sb.append("]");
            sendJson(exchange, 200, sb.toString());
        }

        private void handleCreate(HttpExchange exchange) throws IOException {
            String body = readBody(exchange.getRequestBody());
            Map<String, String> json = parseSimpleJson(body);

            String name = json.getOrDefault("name", "").trim();
            String category = json.getOrDefault("category", "").trim();
            Double price = tryParseDouble(json.get("price"));
            Integer stock = tryParseInt(json.get("stock"));

            if (name.isEmpty() || category.isEmpty() || price == null || stock == null || price < 0 || stock < 0) {
                sendJson(exchange, 400, "{\"error\":\"invalid request\"}");
                return;
            }

            Furniture item = new Furniture(ID_GEN.getAndIncrement(), name, category, price, stock, LocalDateTime.now());
            synchronized (STORE) {
                STORE.add(item);
            }
            sendJson(exchange, 201, item.toJson());
        }

        private void handleUpdate(HttpExchange exchange, int id) throws IOException {
            String body = readBody(exchange.getRequestBody());
            Map<String, String> json = parseSimpleJson(body);

            String name = json.getOrDefault("name", "").trim();
            String category = json.getOrDefault("category", "").trim();
            Double price = tryParseDouble(json.get("price"));
            Integer stock = tryParseInt(json.get("stock"));

            if (name.isEmpty() || category.isEmpty() || price == null || stock == null || price < 0 || stock < 0) {
                sendJson(exchange, 400, "{\"error\":\"invalid request\"}");
                return;
            }

            synchronized (STORE) {
                for (Furniture item : STORE) {
                    if (item.id == id) {
                        item.name = name;
                        item.category = category;
                        item.price = price;
                        item.stock = stock;
                        sendJson(exchange, 200, item.toJson());
                        return;
                    }
                }
            }
            sendJson(exchange, 404, "{\"error\":\"item not found\"}");
        }

        private void handleDelete(HttpExchange exchange, int id) throws IOException {
            synchronized (STORE) {
                boolean removed = STORE.removeIf(item -> item.id == id);
                if (!removed) {
                    sendJson(exchange, 404, "{\"error\":\"item not found\"}");
                    return;
                }
            }
            sendJson(exchange, 200, "{\"message\":\"deleted\"}");
        }
    }

    static class StaticHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                addCors(exchange);
                if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(405, -1);
                    return;
                }

                String path = exchange.getRequestURI().getPath();
                if ("/".equals(path)) {
                    path = "/index.html";
                }

                Path file = WEB_ROOT.resolve(path.substring(1)).normalize();
                if (!file.startsWith(WEB_ROOT) || !Files.exists(file) || Files.isDirectory(file)) {
                    sendText(exchange, 404, "Not Found", "text/plain; charset=utf-8");
                    return;
                }

                String contentType = detectContentType(file.getFileName().toString());
                byte[] bytes = Files.readAllBytes(file);
                exchange.getResponseHeaders().add("Content-Type", contentType);
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            } finally {
                exchange.close();
            }
        }
    }

    static class Furniture {
        int id;
        String name;
        String category;
        double price;
        int stock;
        LocalDateTime createdAt;

        Furniture(int id, String name, String category, double price, int stock, LocalDateTime createdAt) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.price = price;
            this.stock = stock;
            this.createdAt = createdAt;
        }

        String toJson() {
            return "{"
                    + "\"id\":" + id + ","
                    + "\"name\":\"" + escape(name) + "\","
                    + "\"category\":\"" + escape(category) + "\","
                    + "\"price\":" + price + ","
                    + "\"stock\":" + stock + ","
                    + "\"createdAt\":\"" + createdAt + "\""
                    + "}";
        }
    }

    private static void addCors(HttpExchange exchange) {
        Headers h = exchange.getResponseHeaders();
        h.add("Access-Control-Allow-Origin", "*");
        h.add("Access-Control-Allow-Methods", "GET,POST,PUT,DELETE,OPTIONS");
        h.add("Access-Control-Allow-Headers", "Content-Type");
    }

    private static String readBody(InputStream is) throws IOException {
        byte[] buffer = new byte[1024];
        int len;
        StringBuilder sb = new StringBuilder();
        while ((len = is.read(buffer)) != -1) {
            sb.append(new String(buffer, 0, len, StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private static String detectContentType(String filename) {
        if (filename.endsWith(".html")) return "text/html; charset=utf-8";
        if (filename.endsWith(".css")) return "text/css; charset=utf-8";
        if (filename.endsWith(".js")) return "application/javascript; charset=utf-8";
        return "application/octet-stream";
    }

    private static void sendJson(HttpExchange exchange, int statusCode, String json) throws IOException {
        sendText(exchange, statusCode, json, "application/json; charset=utf-8");
    }

    private static void sendText(HttpExchange exchange, int statusCode, String body, String contentType) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static Integer tryParseInt(String s) {
        if (s == null) return null;
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Double tryParseDouble(String s) {
        if (s == null) return null;
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static Map<String, String> parseSimpleJson(String body) {
        Map<String, String> map = new HashMap<>();
        if (body == null) return map;

        Pattern p = Pattern.compile("\"(\\w+)\"\\s*:\\s*(\"([^\"]*)\"|[\\d.\\-]+)");
        Matcher m = p.matcher(body);
        while (m.find()) {
            String key = m.group(1);
            String raw = m.group(2);
            if (raw.startsWith("\"") && raw.endsWith("\"")) {
                raw = raw.substring(1, raw.length() - 1);
            }
            map.put(key, raw);
        }
        return map;
    }
}
