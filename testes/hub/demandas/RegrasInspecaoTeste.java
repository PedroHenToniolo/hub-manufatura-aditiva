package hub.demandas;

import hub.demandas.RegrasInspecao.CheckItem;
import hub.demandas.RegrasInspecao.Result;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RegrasInspecaoTeste {

    static final List<String> REQUIRED = List.of("Preenchimento (infill)", "Altura de camada");

    static List<CheckItem> allConforming() {
        return List.of(new CheckItem("Preenchimento (infill)", "ok", Result.CONFORME),
                new CheckItem("Altura de camada", "ok", Result.CONFORME),
                new CheckItem("Inspeção visual", "sem rebarbas", Result.CONFORME));
    }

    @Test
    void approvalWithCompleteChecklistAndEvidenceHasNoBlockers() {
        assertTrue(RegrasInspecao.approvalBlockers(REQUIRED, allConforming(), 1).isEmpty());
    }

    @Test
    void nonConformingItemBlocksApproval() {
        List<CheckItem> items = List.of(new CheckItem("Preenchimento (infill)", "baixo", Result.NAO_CONFORME),
                new CheckItem("Altura de camada", "ok", Result.CONFORME));
        assertTrue(RegrasInspecao.approvalBlockers(REQUIRED, items, 1).get(0).contains("Preenchimento"));
    }

    @Test
    void notEvaluatedItemBlocksApproval() {
        List<CheckItem> items = List.of(new CheckItem("Preenchimento (infill)", "", Result.NAO_AVALIADO),
                new CheckItem("Altura de camada", "ok", Result.CONFORME));
        assertFalse(RegrasInspecao.approvalBlockers(REQUIRED, items, 1).isEmpty());
    }

    @Test
    void missingProtocolParameterInChecklistBlocksApproval() {
        List<CheckItem> items = List.of(new CheckItem("Altura de camada", "ok", Result.CONFORME));
        assertTrue(RegrasInspecao.approvalBlockers(REQUIRED, items, 1).stream()
                .anyMatch(s -> s.contains("Preenchimento")));
    }

    @Test
    void approvalWithoutEvidenceIsBlocked() {
        assertTrue(RegrasInspecao.approvalBlockers(REQUIRED, allConforming(), 0).stream()
                .anyMatch(s -> s.contains("evidência")));
    }

    @Test
    void emptyChecklistIsBlocked() {
        assertFalse(RegrasInspecao.approvalBlockers(List.of(), List.of(), 1).isEmpty());
    }
}
