package hub;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Cadastro público, pré-verificação automática, pendência, correção e aprovação humana. */
class FluxoParceiroApiTeste extends BaseTesteApi {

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
    void pendingPartnerIsToldWhyAndAdminApprovalPersistsAcrossSessions() {
        assertEquals(201, new Session().post("/api/public/partners",
                registration("aprovacao.admin@teste.local", List.of(printer("Impressora Pendente")))).status());
        Session pending = new Session();
        assertEquals(200, pending.post("/api/auth/login", Map.of("email", "aprovacao.admin@teste.local", "password", "Senha-Teste-2026")).status());

        // Pendente: entra, vê a situação, mas não usa trabalhos nem convida integrantes.
        assertEquals("EM_ANALISE", pending.get("/api/my/dashboard").json().path("accreditation").path("status").asText());
        Response jobs = pending.get("/api/my/jobs");
        assertEquals(403, jobs.status());
        assertEquals("ACCREDITATION_REQUIRED", jobs.json().path("error").path("code").asText());
        assertTrue(jobs.error().contains("aguarda a aprovação"), jobs.error());
        assertEquals(403, pending.post("/api/my/team", Map.of("name", "Fulano", "email", "fulano@teste.local")).status());
        assertEquals(200, pending.get("/api/my/printers").status(), "cadastro de equipamentos continua liberado");

        // Administrador encontra o cadastro pendente e aprova.
        Session admin = login("admin");
        Response list = admin.get("/api/partners?status=EM_ANALISE&q=Ribeir%C3%A3o");
        assertEquals(200, list.status());
        String orgId = list.json().path("items").get(0).path("id").asText();
        Response approved = admin.post("/api/partners/" + orgId + "/accreditation/APPROVE",
                Map.of("justification", "Dados conferidos pelo administrador."));
        assertEquals(200, approved.status(), approved.body());
        assertEquals("[DEMO] Ana Administradora", approved.json().path("accreditation").path("decisions").get(0).path("byName").asText());

        // Nova sessão do parceiro: a aprovação foi gravada e libera as áreas restritas.
        Session again = new Session();
        again.post("/api/auth/login", Map.of("email", "aprovacao.admin@teste.local", "password", "Senha-Teste-2026"));
        assertEquals("APROVADO", again.get("/api/my/dashboard").json().path("accreditation").path("status").asText());
        assertEquals(200, again.get("/api/my/jobs").status());
        assertEquals(201, again.post("/api/my/team", Map.of("name", "Integrante Aprovado", "email", "integrante.aprovado@teste.local")).status());
        assertEquals(403, admin.get("/api/demands").status(), "aprovar credenciamento não dá ao admin acesso às demandas");
    }

    @Test
    void privilegedFieldsSentByThePartnerAreIgnored() {
        Map<String, Object> body = new java.util.HashMap<>(registration("campos.extras@teste.local", List.of(printer("Impressora X"))));
        body.put("roles", List.of("ADMIN"));
        body.put("active", true);
        body.put("orgManager", true);
        body.put("accreditation", Map.of("status", "APROVADO"));
        assertEquals(201, new Session().post("/api/public/partners", body).status());
        Session partner = new Session();
        Response me = partner.post("/api/auth/login", Map.of("email", "campos.extras@teste.local", "password", "Senha-Teste-2026"));
        assertEquals("[\"PARTNER\"]", me.get("roles").toString());

        Map<String, Object> update = Map.of("name", "FabLab Teste Ribeirão", "partnerType", "FABLAB", "city", "Ribeirão Pires", "state", "SP",
                "contact", Map.of("name", "Responsável Teste", "email", "campos.extras@teste.local"),
                "accreditation", Map.of("status", "APROVADO"));
        assertEquals(200, partner.put("/api/my/organization", update).status());
        assertEquals("EM_ANALISE", partner.get("/api/my/dashboard").json().path("accreditation").path("status").asText());
    }

    @Test
    void partnerCannotApproveItselfNorGainAdminRights() {
        new Session().post("/api/public/partners", registration("auto.aprovacao@teste.local", List.of(printer("Impressora Y"))));
        Session partner = new Session();
        Response me = partner.post("/api/auth/login", Map.of("email", "auto.aprovacao@teste.local", "password", "Senha-Teste-2026"));
        String orgId = me.json().path("organization").path("id").asText();
        String userId = me.json().path("id").asText();
        assertEquals(403, partner.post("/api/partners/" + orgId + "/accreditation/APPROVE", Map.of("justification", "Autoaprovação indevida")).status());
        assertEquals(403, partner.put("/api/admin/users/" + userId, Map.of("name", "Eu", "roles", List.of("ADMIN"), "active", true)).status());
        assertEquals(409, partner.post("/api/my/accreditation/resubmit", Map.of()).status(), "reenvio só existe com pendências");
        assertEquals("[\"PARTNER\"]", partner.get("/api/auth/me").get("roles").toString());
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
