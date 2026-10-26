package hub;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Cadastro público, pré-verificação automática, pendência, correção e aprovação humana. */
class PartnerFlowApiTest extends ApiTestBase {

    static Map<String, Object> registration(String email, List<Object> printers) {
        return Map.of(
                "organization", Map.of("name", "FabLab Teste Ribeirão", "partnerType", "FABLAB", "city", "Ribeirão Pires", "state", "SP"),
                "contact", Map.of("name", "Responsável Teste", "email", email),
                "password", "Senha-Teste-2026",
                "availability", Map.of("weeklyHours", 10, "leadTimeDays", 8),
                "printers", printers,
                "consent", true);
    }

    static Map<String, Object> printer(String name) {
        return Map.of("name", name, "technology", "FDM", "materials", List.of("PLA", "PETG"),
                "buildVolume", Map.of("x", 220, "y", 220, "z", 250));
    }

    @Test
    void incompleteRegistrationReturnsFieldErrors() {
        Response r = new Session().post("/api/public/partners", Map.of("organization", Map.of("name", "X"), "printers", List.of()));
        assertEquals(400, r.status());
        var fields = r.json().path("error").path("fields");
        assertTrue(fields.has("organization.partnerType"));
        assertTrue(fields.has("contact.email"));
        assertTrue(fields.has("printers"));
        assertTrue(fields.has("consent"));
    }

    @Test
    void fullAccreditationCycle() {
        Response created = new Session().post("/api/public/partners", registration("novo.parceiro@teste.local", List.of(printer("Impressora A"))));
        assertEquals(201, created.status(), created.body());
        assertTrue(created.json().path("precheck").path("passed").asBoolean());
        assertTrue(created.json().path("precheck").path("disclaimer").asText().contains("não é aprovação"));

        Session partner = new Session();
        assertEquals(200, partner.post("/api/auth/login", Map.of("email", "novo.parceiro@teste.local", "password", "Senha-Teste-2026")).status());
        assertEquals("EM_ANALISE", partner.get("/api/my/dashboard").json().path("accreditation").path("status").asText());
        String orgId = partner.get("/api/my/organization").json().path("id").asText();

        Session staff = login("equipe");
        Response pendency = staff.post("/api/partners/" + orgId + "/accreditation/PENDENCY",
                Map.of("justification", "Envie a ficha técnica da impressora."));
        assertEquals(200, pendency.status(), pendency.body());
        assertEquals("PENDENCIAS", pendency.json().path("accreditation").path("status").asText());

        assertEquals(201, partner.upload("/api/my/documents", "ficha-tecnica.pdf", "%PDF-1.4 teste".getBytes(), Map.of("description", "Ficha técnica")).status());
        assertEquals(200, partner.post("/api/my/accreditation/resubmit", Map.of("note", "Ficha enviada.")).status());

        Session tech = login("tecnico");
        Response approved = tech.post("/api/partners/" + orgId + "/accreditation/APPROVE",
                Map.of("justification", "Documentação conferida pelo responsável técnico."));
        assertEquals(200, approved.status(), approved.body());
        var decisions = approved.json().path("accreditation").path("decisions");
        assertEquals(3, decisions.size());
        assertEquals("[DEMO] Carla Responsável Técnica", decisions.get(2).path("byName").asText());
        assertEquals("APROVADO", partner.get("/api/my/dashboard").json().path("accreditation").path("status").asText());
    }

    @Test
    void approvalIsBlockedWhenPrecheckFails() {
        new Session().post("/api/public/partners", registration("sem.impressora@teste.local", List.of(printer("Única"))));
        Session partner = new Session();
        partner.post("/api/auth/login", Map.of("email", "sem.impressora@teste.local", "password", "Senha-Teste-2026"));
        String printerId = partner.get("/api/my/printers").json().get(0).path("id").asText();
        assertEquals(204, partner.delete("/api/my/printers/" + printerId).status());
        String orgId = partner.get("/api/my/organization").json().path("id").asText();
        assertFalse(partner.get("/api/my/organization").json().path("accreditation").path("precheck").path("passed").asBoolean());

        Response r = login("tecnico").post("/api/partners/" + orgId + "/accreditation/APPROVE", Map.of("justification", "Tentativa de aprovar"));
        assertEquals(422, r.status());
    }

    @Test
    void duplicateEmailIsRejected() {
        Response r = new Session().post("/api/public/partners", registration(demo("parceiro.maua"), List.of(printer("Duplicada"))));
        assertEquals(409, r.status());
    }

    @Test
    void partnerManagesPrintersAvailabilityAndTeam() {
        Session maua = login("parceiro.maua");
        Response added = maua.post("/api/my/printers", Map.of("name", "Nova FDM", "technology", "FDM", "materials", List.of("PLA"),
                "buildVolume", Map.of("x", 200, "y", 200, "z", 200)));
        assertEquals(201, added.status(), added.body());
        Response invalid = maua.post("/api/my/printers", Map.of("name", "Inválida", "technology", "LASER-X", "materials", List.of("OURO")));
        assertEquals(400, invalid.status());

        Response availability = maua.put("/api/my/availability", Map.of("accepting", false, "weeklyHours", 12, "leadTimeDays", 9));
        assertEquals(200, availability.status());
        assertFalse(availability.json().path("availability").path("accepting").asBoolean());

        int teamBefore = maua.get("/api/my/team").json().size();
        Response invite = maua.post("/api/my/team", Map.of("name", "Integrante Teste", "email", "integrante@teste.local"));
        assertEquals(201, invite.status());
        assertTrue(invite.json().path("inviteLink").asText().contains("#token="));
        assertEquals(teamBefore + 1, maua.get("/api/my/team").json().size());
    }

    @Test
    void nonManagerCannotInviteTeamMembers() {
        Session maua = login("parceiro.maua");
        String link = maua.post("/api/my/team", Map.of("name", "Membro", "email", "membro@teste.local")).json().path("inviteLink").asText();
        new Session().post("/api/auth/password/reset", Map.of("token", link.substring(link.indexOf("#token=") + 7), "password", "Membro-Senha-2026"));
        Session member = new Session();
        assertEquals(200, member.post("/api/auth/login", Map.of("email", "membro@teste.local", "password", "Membro-Senha-2026")).status());
        assertEquals(403, member.post("/api/my/team", Map.of("name", "Outro", "email", "outro@teste.local")).status());
        assertEquals(200, member.get("/api/my/printers").status());
    }

    @Test
    void networkInventoryShowsCapacityAcrossPartners() {
        Response inv = login("equipe").get("/api/network/printers?accreditation=APROVADO");
        assertEquals(200, inv.status());
        assertTrue(inv.json().path("total").asInt() >= 4);
        assertTrue(inv.json().path("summary").has("available"));
    }
}
