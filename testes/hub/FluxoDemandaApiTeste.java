package hub;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/** Ciclo completo da demanda: arquivos versionados, correspondência, atribuição, aceite, produção, inspeção e entrega. */
class FluxoDemandaApiTeste extends BaseTesteApi {

    static String protocolId(Session s) {
        return s.get("/api/protocols?q=ENCAIXE").json().path("items").get(0).path("id").asText();
    }

    static String newDemand(Session staff, String title) {
        Response r = staff.post("/api/demands", Map.of("title", title,
                "technicalDescription", "Encaixe impresso conforme protocolo de teste.", "quantity", 1, "priority", "ALTA",
                "dueDate", LocalDate.now().plusDays(15).toString(), "patientRef", "PAC-TESTE-01",
                "protocolId", protocolId(staff), "protocolVersion", 1));
        assertEquals(201, r.status(), r.body());
        return r.json().path("id").asText();
    }

    static String openDemand(Session staff, Session tech, String title) {
        String id = newDemand(staff, title);
        String fileId = staff.stl("/api/demands/" + id + "/files", "peca.stl", "peca.stl").json().path("files").get(0).path("fileId").asText();
        tech.post("/api/demands/" + id + "/files/" + fileId + "/homologate", Map.of("note", "ok"));
        assertEquals("ABERTA", staff.post("/api/demands/" + id + "/actions/OPEN", Map.of()).json().path("status").asText());
        return id;
    }

    static String printerOf(Response matches, String orgFragment) {
        for (JsonNode c : matches.json().path("ranked")) {
            if (c.path("organizationName").asText().contains(orgFragment)) return c.path("printerId").asText();
        }
        throw new IllegalStateException("candidato não encontrado: " + orgFragment);
    }

    static List<Map<String, Object>> fullChecklist() {
        return List.of(
                Map.of("item", "Preenchimento (infill) mínimo", "observed", "ok", "result", "CONFORME"),
                Map.of("item", "Altura de camada", "observed", "ok", "result", "CONFORME"),
                Map.of("item", "Perímetros mínimos", "observed", "ok", "result", "CONFORME"));
    }

    @Test
    void versionedFilesMustBeHomologatedBeforeOpening() {
        Session staff = login("equipe"), tech = login("tecnico");
        String id = newDemand(staff, "Teste de versões");
        staff.stl("/api/demands/" + id + "/files", "v1.stl", "modelo.stl");
        Response v2 = staff.stl("/api/demands/" + id + "/files", "v2.stl", "modelo.stl");
        JsonNode files = v2.json().path("files");
        assertEquals("SUBSTITUIDO", files.get(0).path("status").asText());
        assertEquals(2, files.get(1).path("version").asInt());

        Response blocked = staff.post("/api/demands/" + id + "/actions/OPEN", Map.of());
        assertEquals(422, blocked.status());
        assertTrue(blocked.error().contains("aguarda homologação"));

        assertEquals(403, staff.post("/api/demands/" + id + "/files/" + files.get(1).path("fileId").asText() + "/homologate", Map.of()).status());
        tech.post("/api/demands/" + id + "/files/" + files.get(1).path("fileId").asText() + "/homologate", Map.of("note", "Conferido"));
        Response opened = staff.post("/api/demands/" + id + "/actions/OPEN", Map.of());
        assertEquals("ABERTA", opened.json().path("status").asText());
        assertTrue(opened.json().path("protocol").path("snapshot").path("parameters").size() > 0);
    }

    @Test
    void uploadRejectsDisallowedExtensionAndOversizedFile() {
        Session staff = login("equipe");
        String id = newDemand(staff, "Teste de upload");
        assertEquals(400, staff.upload("/api/demands/" + id + "/files", "virus.exe", new byte[]{1, 2}, Map.of()).status());
        byte[] big = new byte[2 * 1024 * 1024];
        assertEquals(413, staff.upload("/api/demands/" + id + "/files", "grande.stl", big, Map.of()).status());
    }

    @Test
    void matchingExplainsRecommendationAndExclusions() {
        Session staff = login("equipe"), tech = login("tecnico");
        String id = openDemand(staff, tech, "Teste de correspondência");
        Response m = staff.get("/api/demands/" + id + "/matches");
        assertEquals(200, m.status(), m.body());
        assertTrue(m.json().path("note").asText().contains("Não é inteligência artificial"));
        JsonNode top = m.json().path("ranked").get(0);
        assertEquals(4, top.path("breakdown").size());
        assertTrue(top.path("mandatory").toString().contains("Credenciamento vigente"));
        String excluded = m.json().path("excluded").toString();
        assertTrue(excluded.contains("Credenciamento não vigente"), "parceiro suspenso/pendente deve aparecer como excluído");
        assertTrue(excluded.contains("SLA"), "impressora de resina não atende tecnologia FDM");
    }

    @Test
    void sameCapacityCannotBeReservedTwice() throws Exception {
        Session staff = login("equipe"), tech = login("tecnico");
        String a = openDemand(staff, tech, "Concorrência A");
        String b = openDemand(staff, tech, "Concorrência B");
        // Diadema ainda não está aprovada nos dados de demonstração: aprova para ter uma impressora livre.
        String org = staff.get("/api/partners?q=Diadema").json().path("items").get(0).path("id").asText();
        assertEquals(200, tech.post("/api/partners/" + org + "/accreditation/APPROVE", Map.of("justification", "Aprovação de teste")).status());
        String chosen = printerOf(staff.get("/api/demands/" + a + "/matches"), "Diadema");
        var pool = Executors.newFixedThreadPool(2);
        List<Callable<Integer>> calls = List.of(
                () -> login("equipe").post("/api/demands/" + a + "/actions/ASSIGN", Map.of("printerId", chosen)).status(),
                () -> login("equipe").post("/api/demands/" + b + "/actions/ASSIGN", Map.of("printerId", chosen)).status());
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : pool.invokeAll(calls)) statuses.add(f.get());
        pool.shutdown();
        assertEquals(1, statuses.stream().filter(s -> s == 200).count(), "exatamente uma atribuição vence: " + statuses);
        assertTrue(statuses.stream().anyMatch(s -> s == 409 || s == 422), statuses.toString());
    }

    @Test
    void fullLifecycleWithRefusalReworkApprovalDeliveryAndTraceability() {
        Session staff = login("equipe"), tech = login("tecnico");
        Session maua = login("parceiro.maua"), santoAndre = login("parceiro.santoandre");
        String id = openDemand(staff, tech, "Ciclo completo");
        String base = "/api/demands/" + id;

        // Atribuição ao Santo André, que recusa com justificativa: a impressora volta a ficar livre.
        String enderPrinter = printerOf(staff.get(base + "/matches"), "Santo André");
        Response assigned = staff.post(base + "/actions/ASSIGN", Map.of("printerId", enderPrinter, "note", "Primeira opção"));
        assertEquals("AGUARDANDO_ACEITE", assigned.json().path("status").asText(), assigned.body());
        assertEquals(400, santoAndre.post(base + "/actions/REFUSE", Map.of()).status(), "recusa exige justificativa");
        Response refused = santoAndre.post(base + "/actions/REFUSE", Map.of("justification", "Sem material PETG esta semana."));
        assertEquals("Encerrado para sua organização", refused.json().path("statusLabel").asText(), refused.body());
        assertEquals("ABERTA", staff.get(base).json().path("status").asText());

        // Reatribuição ao FabLab Mauá: aceite, produção e conclusão da fabricação.
        String mauaPrinter = printerOf(staff.get(base + "/matches"), "Mauá");
        staff.post(base + "/actions/ASSIGN", Map.of("printerId", mauaPrinter));
        Response job = maua.get(base);
        assertEquals(List.of("ACCEPT", "REFUSE"), job.json().path("allowedActions").findValuesAsText("action"));
        assertEquals(200, maua.download("/api/files/" + job.json().path("files").get(0).path("fileId").asText()).statusCode());
        maua.post(base + "/actions/ACCEPT", Map.of());
        maua.post(base + "/actions/START", Map.of());
        assertEquals(400, maua.post(base + "/actions/FINISH_PRODUCTION", Map.of("quantityProduced", 1)).status(),
                "precisa confirmar uso dos parâmetros autorizados");
        maua.post(base + "/occurrences", Map.of("type", "FALHA_IMPRESSAO", "description", "Descolamento na primeira tentativa."));
        assertEquals("AGUARDANDO_INSPECAO", maua.post(base + "/actions/FINISH_PRODUCTION",
                Map.of("parametersFollowed", true, "quantityProduced", 1, "materialLot", "L-1")).json().path("status").asText());

        // Aprovação bloqueada sem evidência e com item pendente; retrabalho é registrado.
        Response noEvidence = tech.post(base + "/actions/APPROVE", Map.of("justification", "Tentativa sem evidência", "checklist", fullChecklist()));
        assertEquals(422, noEvidence.status());
        tech.upload(base + "/evidence", "medicao.txt", "medidas".getBytes(), Map.of("kind", "INSPECAO"));
        Response partial = tech.post(base + "/actions/APPROVE", Map.of("justification", "Tentativa com item pendente",
                "checklist", List.of(Map.of("item", "Altura de camada", "result", "CONFORME"))));
        assertEquals(422, partial.status());
        assertTrue(partial.error().contains("Preenchimento"));
        assertEquals(403, staff.post(base + "/actions/APPROVE", Map.of("justification", "Equipe não inspeciona", "checklist", fullChecklist())).status());
        Response rework = tech.post(base + "/actions/REWORK", Map.of("justification", "Rebarbas na face interna.",
                "checklist", List.of(Map.of("item", "Inspeção visual", "observed", "rebarbas", "result", "NAO_CONFORME"))));
        assertEquals("RETRABALHO", rework.json().path("status").asText(), rework.body());

        // Conclusão não é possível sem aprovação do ciclo atual.
        maua.post(base + "/actions/RESTART", Map.of());
        maua.post(base + "/actions/FINISH_PRODUCTION", Map.of("parametersFollowed", true, "quantityProduced", 1));
        tech.upload(base + "/evidence", "medicao-2.txt", "medidas ciclo 2".getBytes(), Map.of("kind", "INSPECAO"));
        Response approved = tech.post(base + "/actions/APPROVE", Map.of("justification", "Itens conformes no segundo ciclo.", "checklist", fullChecklist()));
        assertEquals("APROVADA", approved.json().path("status").asText(), approved.body());
        assertEquals(409, staff.post(base + "/actions/COMPLETE", Map.of()).status(), "concluir exige entrega registrada antes");
        staff.post(base + "/actions/REGISTER_DELIVERY", Map.of("deliveredOn", LocalDate.now().toString(), "destination", "Oficina ortopédica"));
        Response done = staff.post(base + "/actions/COMPLETE", Map.of());
        assertEquals("CONCLUIDA", done.json().path("status").asText(), done.body());

        // Rastreabilidade: quem decidiu, quais arquivos (com hash) e quais ciclos.
        JsonNode d = done.json();
        List<String> actions = d.path("history").findValuesAsText("action");
        assertTrue(actions.containsAll(List.of("OPEN", "ASSIGN", "REFUSE", "ACCEPT", "START", "FINISH_PRODUCTION", "REWORK",
                "RESTART", "APPROVE", "REGISTER_DELIVERY", "COMPLETE")), actions.toString());
        assertEquals(2, d.path("assignments").size());
        assertEquals("REFUSE", d.path("assignments").get(0).path("endReason").asText());
        assertEquals(64, d.path("assignments").get(1).path("files").get(0).path("sha256").asText().length());
        assertEquals(2, d.path("inspections").size());
        assertEquals("[DEMO] Carla Responsável Técnica", d.path("inspections").get(1).path("inspectorName").asText());

        // A impressora foi liberada ao aprovar; o parceiro vê a avaliação técnica recebida.
        JsonNode partnerView = maua.get(base).json();
        assertEquals(2, partnerView.path("inspections").size());
        assertFalse(partnerView.toString().contains("PAC-TESTE"));
    }

    @Test
    void laterProtocolChangesDoNotAlterExistingDemands() {
        Session staff = login("equipe"), tech = login("tecnico");
        String id = openDemand(staff, tech, "Imutabilidade do protocolo");
        String before = staff.get("/api/demands/" + id).json().path("protocol").path("snapshot").path("parameters").toString();

        String protocol = protocolId(staff);
        JsonNode p = tech.get("/api/protocols/" + protocol).json();
        int draft = p.path("versions").get(p.path("versions").size() - 1).path("number").asInt();
        Response homologate = tech.post("/api/protocols/" + protocol + "/versions/" + draft + "/homologate", Map.of("justification", "Tentativa"));
        assertEquals(422, homologate.status(), "versão com parâmetro pendente não pode ser homologada");
        tech.put("/api/protocols/" + protocol + "/versions/" + draft, Map.of("parameters", List.of(
                Map.of("name", "Preenchimento (infill) mínimo", "value", "60", "unit", "%"))));
        assertEquals(200, tech.post("/api/protocols/" + protocol + "/versions/" + draft + "/homologate",
                Map.of("justification", "Nova versão de teste")).status());
        assertEquals(422, tech.put("/api/protocols/" + protocol + "/versions/" + draft, Map.of("parameters", List.of())).status(),
                "versão homologada é imutável");

        JsonNode after = staff.get("/api/demands/" + id).json();
        assertEquals(before, after.path("protocol").path("snapshot").path("parameters").toString());
        assertTrue(after.path("protocolUpdate").path("message").asText().contains("continua vinculada"));
    }

    @Test
    void cancellationRequiresJustificationAndReleasesPrinter() {
        Session staff = login("equipe"), tech = login("tecnico");
        String id = openDemand(staff, tech, "Cancelamento");
        String printer = printerOf(staff.get("/api/demands/" + id + "/matches"), "Mauá");
        staff.post("/api/demands/" + id + "/actions/ASSIGN", Map.of("printerId", printer));
        assertEquals(400, staff.post("/api/demands/" + id + "/actions/CANCEL", Map.of()).status());
        assertEquals("CANCELADA", staff.post("/api/demands/" + id + "/actions/CANCEL",
                Map.of("justification", "Demanda substituída por outra.")).json().path("status").asText());
        assertEquals(409, staff.post("/api/demands/" + id + "/actions/OPEN", Map.of()).status());
        Response inventory = staff.get("/api/network/printers?size=100");
        for (JsonNode pr : inventory.json().path("items")) {
            if (pr.path("id").asText().equals(printer)) assertFalse(pr.path("reserved").asBoolean());
        }
    }

    @Test
    void listSupportsSearchFiltersAndPagination() {
        Session staff = login("equipe");
        Response page = staff.get("/api/demands?size=2&page=1");
        assertEquals(2, page.json().path("items").size());
        assertTrue(page.json().path("total").asInt() >= 6);
        assertEquals(1, staff.get("/api/demands?status=CONCLUIDA&q=adulto").json().path("total").asInt());
        assertEquals(200, staff.get("/api/demands?view=producao").status());
        assertEquals(400, staff.get("/api/demands?status=INVENTADO").status());
    }

    @Test
    void pendingFilesFilterListsOnlyDemandsAwaitingFileHomologation() {
        JsonNode items = login("equipe").get("/api/demands?pendingFiles=true&size=100").json().path("items");
        assertTrue(items.size() >= 1);
        for (JsonNode d : items) assertTrue(List.of("RASCUNHO", "ABERTA").contains(d.path("status").asText()));
    }

    @Test
    void openDemandKeepsItsDueDateAndItsProtocolEvenAfterRetirement() {
        Session staff = login("equipe"), tech = login("tecnico");
        String protocol = tech.post("/api/protocols", Map.of("code", "PROT-TESTE-RETIRADA", "title", "Protocolo de teste")).json().path("id").asText();
        tech.put("/api/protocols/" + protocol + "/versions/1", Map.of("requirements", Map.of("technology", "FDM", "materials", List.of("PETG")),
                "parameters", List.of(Map.of("name", "Altura de camada", "value", "0,2", "unit", "mm"))));
        assertEquals(200, tech.post("/api/protocols/" + protocol + "/versions/1/homologate", Map.of("justification", "Teste de retirada")).status());
        Map<String, Object> body = new java.util.HashMap<>(Map.of("title", "Teste de retirada",
                "technicalDescription", "Demanda para testar versão retirada.", "quantity", 1, "priority", "MEDIA",
                "dueDate", LocalDate.now().plusDays(10).toString(), "protocolId", protocol, "protocolVersion", 1));
        String id = staff.post("/api/demands", body).json().path("id").asText();
        String fileId = staff.stl("/api/demands/" + id + "/files", "p.stl", "p.stl").json().path("files").get(0).path("fileId").asText();
        tech.post("/api/demands/" + id + "/files/" + fileId + "/homologate", Map.of());
        assertEquals("ABERTA", staff.post("/api/demands/" + id + "/actions/OPEN", Map.of()).json().path("status").asText());
        assertEquals(200, tech.post("/api/protocols/" + protocol + "/versions/1/retire", Map.of("justification", "Substituída")).status());

        body.put("title", "Teste de retirada (editada)");
        Response edited = staff.put("/api/demands/" + id, body);
        assertEquals(200, edited.status(), edited.body());
        assertEquals(1, edited.json().path("protocol").path("snapshot").path("parameters").size());

        body.remove("dueDate");
        assertEquals(400, staff.put("/api/demands/" + id, body).status(), "demanda aberta não pode perder o prazo");
    }

    @Test
    void reservedPrinterCapabilitiesAreFrozen() {
        Session staff = login("equipe"), tech = login("tecnico");
        String id = openDemand(staff, tech, "Capacidade congelada");
        String printer = printerOf(staff.get("/api/demands/" + id + "/matches"), "Mauá");
        staff.post("/api/demands/" + id + "/actions/ASSIGN", Map.of("printerId", printer));
        Response change = login("parceiro.maua").put("/api/my/printers/" + printer, Map.of("name", "Trocada", "technology", "FDM",
                "materials", List.of("PLA"), "buildVolume", Map.of("x", 250, "y", 210, "z", 220)));
        assertEquals(422, change.status(), change.body());
        staff.post("/api/demands/" + id + "/actions/CANCEL", Map.of("justification", "Fim do teste de reserva."));
    }

    @Test
    void dashboardAndReportsAggregateOperationalData() {
        Session staff = login("equipe");
        JsonNode dash = staff.get("/api/dashboard").json();
        assertTrue(dash.path("byStatus").path("CONCLUIDA").path("count").asInt() >= 1);
        Map.of("awaitingInspection", "AGUARDANDO_INSPECAO", "awaitingAcceptance", "AGUARDANDO_ACEITE",
                "openUnassigned", "ABERTA", "readyToComplete", "ENTREGA_REGISTRADA").forEach((field, status) ->
                assertEquals(dash.path("byStatus").required(status).required("count"), dash.path("pending").required(field)));
        assertTrue(dash.path("capacity").has("printersAvailable"));
        JsonNode report = staff.get("/api/reports").json();
        assertTrue(report.path("inspections").path("APROVADA").asInt() >= 1);
        assertTrue(report.path("production").path("completed").asInt() >= 1);
    }
}
