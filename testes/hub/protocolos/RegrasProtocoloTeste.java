package hub.protocolos;

import org.bson.Document;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RegrasProtocoloTeste {

    static Document param(String name, String value) {
        return new Document("name", name).append("value", value).append("status", RegrasProtocolo.statusOf(value));
    }

    @Test
    void parameterWithoutValueIsPendingDefinition() {
        assertEquals("PENDENTE", RegrasProtocolo.statusOf(null));
        assertEquals("PENDENTE", RegrasProtocolo.statusOf("  "));
        assertEquals("DEFINIDO", RegrasProtocolo.statusOf("20"));
    }

    @Test
    void pendingParameterBlocksHomologation() {
        List<String> blockers = RegrasProtocolo.homologationBlockers(List.of(param("Infill mínimo", null), param("Camada", "0.2")));
        assertEquals(1, blockers.size());
        assertTrue(blockers.get(0).contains("Infill mínimo"));
    }

    @Test
    void versionWithoutParametersCannotBeHomologated() {
        assertFalse(RegrasProtocolo.homologationBlockers(List.of()).isEmpty());
    }

    @Test
    void fullyDefinedVersionCanBeHomologated() {
        assertTrue(RegrasProtocolo.homologationBlockers(List.of(param("Camada", "0.2"))).isEmpty());
    }
}
