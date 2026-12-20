package com.nhs.myownspace.global.storage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** 테스트용 가짜 Supabase Storage. 실제로 나간 HTTP 요청 횟수/순서를 확인하기 위해 사용 */
class FakeSupabase {

    private static final String BASE = "/storage/v1/object/";
    private final ObjectMapper json = new ObjectMapper();
    private final HttpServer server;

    /** "SIGN a,b" / "UPLOAD" / "DELETE a,b" 형태의 요청 기록 */
    final List<String> requests = new CopyOnWriteArrayList<>();
    /** 존재하지 않는 파일(서명 실패) */
    final Set<String> missing = ConcurrentHashMap.newKeySet();
    volatile boolean failDeletes = false;
    /** 요청을 받는 순간 실행 (이 시점의 DB 상태를 확인하는 용도) */
    volatile Runnable onRequest = () -> {};

    FakeSupabase() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "fake-supabase");
            t.setDaemon(true);
            return t;
        }));
        server.createContext(BASE, this::handle);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void reset() {
        requests.clear();
        missing.clear();
        failDeletes = false;
        onRequest = () -> {};
    }

    long count(String kind) {
        return requests.stream().filter(r -> r.startsWith(kind)).count();
    }

    private void handle(HttpExchange ex) throws IOException {
        byte[] body = ex.getRequestBody().readAllBytes();
        String path = ex.getRequestURI().getPath().substring(BASE.length());
        onRequest.run();

        if (ex.getRequestMethod().equals("DELETE")) {
            String target = path.contains("/") ? path.substring(path.indexOf('/') + 1) : join(json.readTree(body).get("prefixes"));
            requests.add("DELETE " + target);
            respond(ex, failDeletes ? 500 : 200, List.of());
        } else if (path.startsWith("sign/")) {
            String rest = path.substring("sign/".length());
            if (rest.contains("/")) { // 1개씩 서명
                String object = rest.substring(rest.indexOf('/') + 1);
                requests.add("SIGN " + object);
                respond(ex, missing.contains(object) ? 400 : 200, Map.of("signedURL", signed(rest)));
            } else { // 일괄 서명
                JsonNode paths = json.readTree(body).get("paths");
                requests.add("SIGN " + join(paths));
                List<Map<String, Object>> result = new ArrayList<>();
                paths.forEach(p -> {
                    Map<String, Object> item = new java.util.HashMap<>();
                    boolean gone = missing.contains(p.asText());
                    item.put("path", p.asText());
                    item.put("error", gone ? "Either the object does not exist or you do not have access to it" : null);
                    item.put("signedURL", gone ? null : signed(rest + "/" + p.asText()));
                    result.add(item);
                });
                respond(ex, 200, result);
            }
        } else {
            requests.add("UPLOAD");
            respond(ex, 200, Map.of("Key", path));
        }
    }

    private static String signed(String bucketAndPath) {
        return "/object/sign/" + bucketAndPath + "?token=t";
    }

    private static String join(JsonNode array) {
        List<String> list = new ArrayList<>();
        array.forEach(n -> list.add(n.asText()));
        return String.join(",", list);
    }

    private void respond(HttpExchange ex, int status, Object body) throws IOException {
        byte[] bytes = json.writeValueAsBytes(body);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }
}
