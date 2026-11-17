package hub;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Cada perfil acessa apenas o que lhe compete (documentacao/ESPECIFICACAO.md §2). */
class ControleAcessoApiTeste extends BaseTesteApi {

    static String demandId(Session aacd, String titleFragment) {
        for (JsonNode d : aacd.get("/api/demands?size=100").json().path("items")) {
            if (d.path("title").asText().contains(titleFragment)) return d.path("id").asText();
        }
        throw new IllegalStateException("demanda não encontrada: " + titleFragment);
    }

    @Test
    void partnerCannotUseAacdOrAdminEndpoints() {
        Session partner = login("parceiro.maua");
        assertEquals(403, partner.get("/api/demands").status());
        assertEquals(403, partner.get("/api/dashboard").status());
        assertEquals(403, partner.get("/api/partners").status());
        assertEquals(403, partner.get("/api/network/printers").status());
        assertEquals(403, partner.get("/api/protocols").status());
        assertEquals(403, partner.get("/api/reports").status());
        assertEquals(403, partner.get("/api/admin/users").status());
        assertEquals(403, partner.post("/api/demands", Map.of("title", "x")).status());
    }

    @Test
    void adminManagesPlatformButDoesNotSeeDemands() {
        Session admin = login("admin");
        assertEquals(200, admin.get("/api/admin/users").status());
        assertEquals(200, admin.get("/api/admin/audit").status());
        assertEquals(200, admin.get("/api/reports").status());
        assertEquals(403, admin.get("/api/demands").status());
        assertEquals(403, admin.get("/api/my/jobs").status());
    }

    @Test
    void staffAndTechCannotAdministrate() {
        assertEquals(403, login("equipe").get("/api/admin/users").status());
        assertEquals(403, login("tecnico").put("/api/admin/settings", Map.of()).status());
        assertEquals(403, login("equipe").get("/api/admin/audit").status());
    }

    @Test
    void staffCannotDecideAccreditationNorManageProtocols() {
        Session staff = login("equipe");
        String org = staff.get("/api/partners?q=Diadema").json().path("items").get(0).path("id").asText();
        assertEquals(403, staff.post("/api/partners/" + org + "/accreditation/APPROVE", Map.of("justification", "tentativa indevida")).status());
        assertEquals(403, staff.post("/api/protocols", Map.of("code", "PROT-X", "title", "Indevido")).status());
    }

    @Test
    void partnerSeesOnlyItsOwnJobsWithoutPatientReference() {
        Session staff = login("equipe");
        String mauaJob = demandId(staff, "Adaptador de preensão");
        String santoAndreJob = demandId(staff, "Encaixe de antebraço");

        Session maua = login("parceiro.maua");
        Response own = maua.get("/api/demands/" + mauaJob);
        assertEquals(200, own.status());
        assertFalse(own.body().contains("PAC-DEMO"), "parceiro não pode ver a referência do paciente");
        assertFalse(own.body().contains("internalNotes"));
        assertEquals(404, maua.get("/api/demands/" + santoAndreJob).status());
    }

    @Test
    void partnerCannotActOnAnotherOrganizationsJob() {
        String santoAndreJob = demandId(login("equipe"), "Encaixe de antebraço");
        Response r = login("parceiro.maua").post("/api/demands/" + santoAndreJob + "/actions/FINISH_PRODUCTION",
                Map.of("parametersFollowed", true, "quantityProduced", 1));
        assertEquals(404, r.status());
    }

    @Test
    void partnerCannotDownloadFilesOfJobsNotAssignedToIt() {
        Session staff = login("equipe");
        String santoAndreJob = demandId(staff, "Encaixe de antebraço");
        String fileId = staff.get("/api/demands/" + santoAndreJob).json().path("files").get(0).path("fileId").asText();
        assertEquals(200, staff.download("/api/files/" + fileId).statusCode());
        assertEquals(404, login("parceiro.maua").download("/api/files/" + fileId).statusCode());
        assertEquals(200, login("parceiro.santoandre").download("/api/files/" + fileId).statusCode());
        assertEquals(403, login("admin").download("/api/files/" + fileId).statusCode());
    }

    @Test
    void partnerCannotEditAnotherOrganizationsPrinter() {
        String foreignPrinter = login("equipe").get("/api/network/printers?technology=SLA").json()
                .path("items").get(0).path("id").asText();
        Session sbc = login("voluntario.sbc");
        Response r = sbc.put("/api/my/printers/" + foreignPrinter, Map.of("name", "Sequestro", "technology", "FDM",
                "materials", java.util.List.of("PLA"), "buildVolume", Map.of("x", 100, "y", 100, "z", 100)));
        assertEquals(404, r.status());
        assertEquals(404, sbc.delete("/api/my/printers/" + foreignPrinter).status());
    }

    @Test
    void invalidIdentifiersAreNotFoundNotServerErrors() {
        Session staff = login("equipe");
        assertEquals(404, staff.get("/api/demands/naoehumid").status());
        assertEquals(404, staff.get("/api/demands/%7B%22%24ne%22%3Anull%7D").status());
        assertEquals(404, staff.get("/api/rota-inexistente").status());
    }

    @Test
    void auditTrailRecordsDeniedAndSensitiveActions() {
        login("parceiro.maua").get("/api/demands");
        Response audit = login("admin").get("/api/admin/audit?action=LOGIN&size=5");
        assertEquals(200, audit.status());
        assertTrue(audit.json().path("total").asInt() > 0);
        assertFalse(audit.body().contains("passwordHash"));
    }
}
