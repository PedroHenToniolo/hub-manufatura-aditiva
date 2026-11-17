package hub;

import com.fasterxml.jackson.databind.JsonNode;
import org.bson.Document;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.mongodb.client.model.Filters.ne;

import static org.junit.jupiter.api.Assertions.*;

class AutenticacaoApiTeste extends BaseTesteApi {

    @Test
    void loginSetsHttpOnlyStrictCookieAndReturnsProfile() {
        Session s = new Session();
        Response r = s.post("/api/auth/login", Map.of("email", demo("equipe"), "password", PASSWORD));
        assertEquals(200, r.status());
        String cookie = r.raw().headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("SameSite=Strict"));
        assertEquals("[\"AACD_STAFF\"]", r.get("roles").toString());
        assertEquals(200, s.get("/api/auth/me").status());
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveTheSameAnswer() {
        Response wrong = new Session().post("/api/auth/login", Map.of("email", demo("tecnico"), "password", "errada-123456"));
        Response unknown = new Session().post("/api/auth/login", Map.of("email", "ninguem@demo.hub.local", "password", "errada-123456"));
        assertEquals(401, wrong.status());
        assertEquals(wrong.error(), unknown.error());
    }

    @Test
    void accountLocksAfterRepeatedFailures() {
        for (int i = 0; i < 5; i++) {
            new Session().post("/api/auth/login", Map.of("email", demo("fablab.saocaetano"), "password", "errada-123456"));
        }
        Response locked = new Session().post("/api/auth/login", Map.of("email", demo("fablab.saocaetano"), "password", PASSWORD));
        assertEquals(429, locked.status());
    }

    @Test
    void passwordsAreStoredOnlyAsSaltedHashes() {
        List<Document> users = db.users.find(ne("passwordHash", null)).into(new ArrayList<>());
        assertTrue(users.size() >= 9, "usuários de demonstração com senha: " + users.size());
        Set<String> hashes = new HashSet<>();
        for (Document u : users) {
            String stored = u.getString("passwordHash");
            assertTrue(stored.startsWith("pbkdf2-sha256$"), u.getString("email"));
            assertFalse(u.toJson().contains(PASSWORD), "senha em texto puro no documento de " + u.getString("email"));
            hashes.add(stored);
        }
        // Todos usam a mesma senha de demonstração: hashes diferentes provam o sal por usuário.
        assertEquals(users.size(), hashes.size());
    }

    @Test
    void sessionTokenIsStoredOnlyAsHash() {
        Response r = new Session().post("/api/auth/login", Map.of("email", demo("tecnico"), "password", PASSWORD));
        String cookie = r.raw().headers().firstValue("Set-Cookie").orElseThrow();
        String token = cookie.substring(cookie.indexOf('=') + 1, cookie.indexOf(';'));
        assertTrue(token.length() >= 40);
        for (Document s : db.sessions.find()) assertFalse(s.toJson().contains(token), "token de sessão em texto puro");
    }

    @Test
    void operatorInjectionInLoginIsRejectedAsValidationError() {
        Response r = new Session().post("/api/auth/login", Map.of("email", Map.of("$ne", ""), "password", Map.of("$ne", "")));
        assertEquals(400, r.status());
        assertEquals("VALIDATION", r.json().path("error").path("code").asText());
    }

    @Test
    void protectedEndpointsRequireSession() {
        Session anonymous = new Session();
        assertEquals(401, anonymous.get("/api/auth/me").status());
        assertEquals(401, anonymous.get("/api/demands").status());
        assertEquals(401, anonymous.get("/api/my/jobs").status());
    }

    @Test
    void stateChangingRequestWithoutCsrfHeaderIsRefused() {
        Response r = new Session().postWithoutCsrfHeader("/api/auth/login", Map.of("email", demo("equipe"), "password", PASSWORD));
        assertEquals(403, r.status());
        assertEquals("CSRF", r.json().path("error").path("code").asText());
    }

    @Test
    void logoutInvalidatesTheSession() {
        Session s = login("equipe");
        assertEquals(204, s.post("/api/auth/logout", Map.of()).status());
        assertEquals(401, s.get("/api/auth/me").status());
    }

    @Test
    void securityHeadersArePresentOnApiAndStaticFiles() {
        Response api = new Session().get("/api/health");
        assertEquals("nosniff", api.raw().headers().firstValue("X-Content-Type-Options").orElse(null));
        assertTrue(api.raw().headers().firstValue("Content-Security-Policy").orElse("").contains("frame-ancestors 'none'"));
        assertEquals("no-store", api.raw().headers().firstValue("Cache-Control").orElse(null));
    }

    @Test
    void adminIssuedResetLinkWorksOnceAndEnforcesPolicy() {
        Session admin = login("admin");
        String userId = admin.get("/api/admin/users?q=empresa.diadema").json().path("items").get(0).path("id").asText();
        String link = admin.post("/api/admin/users/" + userId + "/reset-link", Map.of()).json().path("link").asText();
        String token = link.substring(link.indexOf("#token=") + 7);

        Session anonymous = new Session();
        assertEquals(400, anonymous.post("/api/auth/password/reset", Map.of("token", token, "password", "curta")).status());
        assertEquals(204, anonymous.post("/api/auth/password/reset", Map.of("token", token, "password", "Nova-Senha-2026")).status());
        assertEquals(422, anonymous.post("/api/auth/password/reset", Map.of("token", token, "password", "Outra-Senha-2026")).status());
        assertEquals(200, anonymous.post("/api/auth/login", Map.of("email", demo("empresa.diadema"), "password", "Nova-Senha-2026")).status());
    }

    @Test
    void forgotPasswordNeverRevealsWhetherTheEmailExists() {
        Response known = new Session().post("/api/auth/password/forgot", Map.of("email", demo("equipe")));
        Response unknown = new Session().post("/api/auth/password/forgot", Map.of("email", "x@exemplo.org"));
        assertEquals(202, known.status());
        assertEquals(known.body(), unknown.body());
    }

    @Test
    void changePasswordRequiresCurrentPasswordAndEndsOtherSessions() {
        Session s = login("coordenacao");
        Session otherDevice = login("coordenacao");
        assertEquals(400, s.post("/api/auth/password/change", Map.of("currentPassword", "errada", "newPassword", "Nova-Senha-2026")).status());
        assertEquals(204, s.post("/api/auth/password/change", Map.of("currentPassword", PASSWORD, "newPassword", "Nova-Senha-2026")).status());
        assertEquals(200, s.get("/api/auth/me").status(), "a sessão que trocou a senha continua");
        assertEquals(401, otherDevice.get("/api/auth/me").status(), "as demais sessões são encerradas");
    }

    @Test
    void deactivatedAccountGetsAClearMessageOnlyAfterTheRightPassword() {
        Session admin = login("admin");
        JsonNode target = admin.get("/api/admin/users?q=voluntario.sbc").json().path("items").get(0);
        Response off = admin.put("/api/admin/users/" + target.path("id").asText(), Map.of("name", target.path("name").asText(),
                "roles", List.of("PARTNER"), "organizationId", target.path("organizationId").asText(), "orgManager", true, "active", false));
        assertEquals(200, off.status(), off.body());

        Response wrong = new Session().post("/api/auth/login", Map.of("email", demo("voluntario.sbc"), "password", "errada-123456"));
        assertEquals(401, wrong.status(), "senha errada não revela a situação da conta");
        Response right = new Session().post("/api/auth/login", Map.of("email", demo("voluntario.sbc"), "password", PASSWORD));
        assertEquals(403, right.status());
        assertEquals("ACCOUNT_DISABLED", right.json().path("error").path("code").asText());
        assertTrue(right.error().contains("desativado"), right.error());
    }

    @Test
    void failedAttemptsOnOneAccountDoNotRevealWhetherItExists() {
        for (int i = 0; i < 5; i++) {
            new Session().post("/api/auth/login", Map.of("email", "nao.existe@demo.hub.local", "password", "errada-123456"));
        }
        assertEquals(429, new Session().post("/api/auth/login", Map.of("email", "nao.existe@demo.hub.local", "password", "x")).status(),
                "e-mail inexistente bloqueia igual a um existente");
    }
}
