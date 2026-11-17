package hub;

import com.fasterxml.jackson.databind.JsonNode;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import hub.banco.BancoDados;
import hub.comum.Json;
import io.javalin.Javalin;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * Sobe a aplicação real numa porta livre, com um banco MongoDB exclusivo por classe de teste
 * (descartado ao final) e os dados fictícios de demonstração.
 */
public abstract class BaseTesteApi {
    protected static final String PASSWORD = "Demo-Senha-2026";
    /** Chave fictícia, só dos testes. */
    protected static final String DATA_KEY = "dGVzdGVzLWNoYXZlLWZpY3RpY2lhLTMyLWJ5dGVzLSE=";
    protected static MongoClient client;
    protected static BancoDados db;
    protected static Javalin app;
    protected static String base;

    @BeforeAll
    static void startApp() {
        String mongoUri = System.getenv().getOrDefault("MONGO_URI", "mongodb://127.0.0.1:27017");
        Configuracao config = Configuracao.from(Map.ofEntries(
                Map.entry("APP_ENV", "test"), Map.entry("MONGO_URI", mongoUri),
                Map.entry("MONGO_DB", "hub_test_" + UUID.randomUUID().toString().substring(0, 8)),
                Map.entry("PBKDF2_ITERATIONS", "1000"), Map.entry("COOKIE_SECURE", "false"),
                Map.entry("SEED_DEMO", "true"), Map.entry("DEMO_PASSWORD", PASSWORD), Map.entry("DATA_ENCRYPTION_KEY", DATA_KEY),
                Map.entry("UPLOAD_MAX_MB", "1"), Map.entry("PUBLIC_ORIGIN", "http://localhost"),
                Map.entry("AUTH_RATE_LIMIT", "10000"), Map.entry("REGISTER_RATE_LIMIT", "10000")));
        client = MongoClients.create(config.mongoUri());
        db = new BancoDados(client, config.mongoDb());
        app = Aplicacao.create(Aplicacao.Services.wire(config, db)).start(0);
        base = "http://localhost:" + app.port();
    }

    @AfterAll
    static void stopApp() {
        if (app != null) app.stop();
        if (db != null) db.database.drop();
        if (client != null) client.close();
    }

    protected static String demo(String login) { return login + "@demo.hub.local"; }

    protected static Session login(String login) {
        Session s = new Session();
        Response r = s.post("/api/auth/login", Map.of("email", demo(login), "password", PASSWORD));
        if (r.status() != 200) throw new IllegalStateException("login falhou para " + login + ": " + r.body());
        return s;
    }

    protected record Response(int status, JsonNode json, String body, HttpResponse<String> raw) {
        public JsonNode get(String field) { return json.get(field); }
        public String error() { return json.path("error").path("message").asText(); }
    }

    /** Cliente HTTP com cookies próprios (um usuário por sessão). */
    protected static final class Session {
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

        public Response get(String path) { return send(request(path).GET()); }

        public Response post(String path, Object body) { return send(json(request(path), "POST", body)); }

        public Response put(String path, Object body) { return send(json(request(path), "PUT", body)); }

        public Response delete(String path) { return send(request(path).header("X-Requested-With", "hub").DELETE()); }

        public Response upload(String path, String filename, byte[] content, Map<String, String> fields) {
            String boundary = "----hub" + UUID.randomUUID();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                for (var f : fields.entrySet()) {
                    out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + f.getKey() + "\"\r\n\r\n"
                            + f.getValue() + "\r\n").getBytes(StandardCharsets.UTF_8));
                }
                out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + filename
                        + "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(content);
                out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return send(request(path).header("X-Requested-With", "hub")
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())));
        }

        public Response stl(String path, String filename, String logicalName) {
            return upload(path, filename, ("solid t\nendsolid t\n" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8),
                    logicalName == null ? Map.of() : Map.of("name", logicalName));
        }

        public HttpResponse<byte[]> download(String path) {
            try {
                return http.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            } catch (IOException | InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }

        /** Requisição sem o cabeçalho anti-CSRF, para testar a proteção. */
        public Response postWithoutCsrfHeader(String path, Object body) {
            try {
                return send(request(path).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(Json.MAPPER.writeValueAsString(body))));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        private HttpRequest.Builder request(String path) { return HttpRequest.newBuilder(URI.create(base + path)); }

        private HttpRequest.Builder json(HttpRequest.Builder b, String method, Object body) {
            try {
                return b.header("Content-Type", "application/json").header("X-Requested-With", "hub")
                        .method(method, HttpRequest.BodyPublishers.ofString(Json.MAPPER.writeValueAsString(body == null ? Map.of() : body)));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        private Response send(HttpRequest.Builder b) {
            try {
                HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
                JsonNode node = r.body() == null || r.body().isBlank() ? Json.MAPPER.createObjectNode() : Json.MAPPER.readTree(r.body());
                return new Response(r.statusCode(), node, r.body(), r);
            } catch (IOException | InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
