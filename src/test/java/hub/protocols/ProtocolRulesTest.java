package hub.protocols;

import org.bson.Document;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProtocolRulesTest {

    static Document param(String name, String value) {
        return new Document("name", name).append("value", value).append("status", ProtocolRules.statusOf(value));
    }

    @Test
    void parameterWithoutValueIsPendingDefinition() {
        assertEquals("PENDENTE", ProtocolRules.statusOf(null));
        assertEquals("PENDENTE", ProtocolRules.statusOf("  "));
        assertEquals("DEFINIDO", ProtocolRules.statusOf("20"));
    }

    @Test
    void pendingParameterBlocksHomologation() {
        List<String> blockers = ProtocolRules.homologationBlockers(List.of(param("Infill mínimo", null), param("Camada", "0.2")));
        assertEquals(1, blockers.size());
        assertTrue(blockers.get(0).contains("Infill mínimo"));
    }

    @Test
    void versionWithoutParametersCannotBeHomologated() {
        assertFalse(ProtocolRules.homologationBlockers(List.of()).isEmpty());
    }

    @Test
    void fullyDefinedVersionCanBeHomologated() {
        assertTrue(ProtocolRules.homologationBlockers(List.of(param("Camada", "0.2"))).isEmpty());
    }
}
