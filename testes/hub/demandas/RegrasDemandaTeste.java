package hub.demandas;

import org.bson.Document;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RegrasDemandaTeste {

    static Document file(String status) {
        return new Document("name", "encaixe.stl").append("version", 1).append("status", status);
    }

    static Document draft(List<Document> files) {
        return new Document("title", "Encaixe").append("technicalDescription", "Encaixe de punho")
                .append("quantity", 1).append("dueDate", "2026-12-01")
                .append("protocol", new Document("protocolId", "x").append("version", 1))
                .append("files", files);
    }

    static final Document HOMOLOGATED_VERSION = new Document("status", "HOMOLOGADA");

    @Test
    void readyDraftHasNoBlockers() {
        assertTrue(RegrasDemanda.openBlockers(draft(List.of(file("HOMOLOGADO"))), HOMOLOGATED_VERSION).isEmpty());
    }

    @Test
    void pendingFileBlocksOpening() {
        List<String> b = RegrasDemanda.openBlockers(draft(List.of(file("PENDENTE"))), HOMOLOGATED_VERSION);
        assertTrue(b.stream().anyMatch(s -> s.contains("homologação")));
    }

    @Test
    void replacedFilesAreIgnoredButAtLeastOneCurrentFileIsRequired() {
        assertFalse(RegrasDemanda.openBlockers(draft(List.of(file("SUBSTITUIDO"))), HOMOLOGATED_VERSION).isEmpty());
        assertTrue(RegrasDemanda.openBlockers(draft(List.of(file("SUBSTITUIDO"), file("HOMOLOGADO"))), HOMOLOGATED_VERSION).isEmpty());
    }

    @Test
    void protocolMustBeSelectedAndHomologated() {
        Document noProtocol = draft(List.of(file("HOMOLOGADO"))).append("protocol", null);
        assertFalse(RegrasDemanda.openBlockers(noProtocol, null).isEmpty());
        assertFalse(RegrasDemanda.openBlockers(draft(List.of(file("HOMOLOGADO"))), new Document("status", "RASCUNHO")).isEmpty());
        assertFalse(RegrasDemanda.openBlockers(draft(List.of(file("HOMOLOGADO"))), new Document("status", "RETIRADA")).isEmpty());
    }

    @Test
    void dueDateIsRequiredToOpen() {
        Document d = draft(List.of(file("HOMOLOGADO"))).append("dueDate", null);
        assertTrue(RegrasDemanda.openBlockers(d, HOMOLOGATED_VERSION).stream().anyMatch(s -> s.contains("prazo")));
    }

    @Test
    void completionRequiresApprovedInspectionOfCurrentCycleAndDelivery() {
        Document approved = new Document("cycle", 2).append("result", "APROVADA");
        Document ok = new Document("productionCycle", 2).append("inspections", List.of(approved))
                .append("delivery", new Document("deliveredOn", "2026-11-20"));
        assertTrue(RegrasDemanda.completeBlockers(ok).isEmpty());

        Document oldApproval = new Document("productionCycle", 3).append("inspections", List.of(approved))
                .append("delivery", new Document("deliveredOn", "2026-11-20"));
        assertFalse(RegrasDemanda.completeBlockers(oldApproval).isEmpty());

        Document noDelivery = new Document("productionCycle", 2).append("inspections", List.of(approved));
        assertFalse(RegrasDemanda.completeBlockers(noDelivery).isEmpty());
    }

    @Test
    void protocolRequirementsAreAFloorTheDemandCannotRemove() {
        Document protocol = new Document("technology", "FDM").append("materials", List.of("PETG"))
                .append("minVolume", new Document("x", 100).append("y", 100).append("z", 100));
        Document demandWithoutMaterials = new Document("technology", "SLA").append("materials", List.of());
        Document effective = RegrasDemanda.effectiveRequirements(demandWithoutMaterials, protocol);
        assertEquals("FDM", effective.getString("technology"));
        assertEquals(List.of("PETG"), effective.getList("materials", String.class));
        assertEquals(protocol.get("minVolume"), effective.get("minVolume"));
    }

    @Test
    void demandMayAddRequirementsWhereTheProtocolIsSilent() {
        Document protocol = new Document("technology", null).append("materials", List.of("PETG"));
        Document demand = new Document("technology", "FDM").append("materials", List.of("TPU"))
                .append("minVolume", new Document("x", 50).append("y", 50).append("z", 50));
        Document effective = RegrasDemanda.effectiveRequirements(demand, protocol);
        assertEquals("FDM", effective.getString("technology"));
        assertEquals(List.of("PETG", "TPU"), effective.getList("materials", String.class));
        assertEquals(demand.get("minVolume"), effective.get("minVolume"));
    }

    @Test
    void reworkAfterApprovalAttemptInvalidatesCompletion() {
        Document rework = new Document("cycle", 1).append("result", "RETRABALHO");
        Document d = new Document("productionCycle", 1).append("inspections", List.of(rework))
                .append("delivery", new Document("deliveredOn", "2026-11-20"));
        assertFalse(RegrasDemanda.completeBlockers(d).isEmpty());
    }
}
