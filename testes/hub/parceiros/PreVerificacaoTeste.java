package hub.parceiros;

import hub.parceiros.PreVerificacao.*;
import hub.recomendacao.Recomendador.Volume;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PreVerificacaoTeste {

    static final OrgInfo COMPLETE_ORG = new OrgInfo("[DEMO] FabLab", "FABLAB", "Responsável", "r@demo.hub", "Mauá", "SP", 20, 7);
    static final PrinterInfo GOOD_PRINTER = new PrinterInfo("P1", "FDM", List.of("PLA", "PETG"), new Volume(220, 220, 250), "DISPONIVEL");
    static final Requirements NOT_CONFIGURED = new Requirements(List.of(), List.of(), null, 1);

    @Test
    void completeRegistrationWithUnconfiguredRequirementsPassesWithWarnings() {
        Result r = PreVerificacao.run(COMPLETE_ORG, List.of(GOOD_PRINTER), NOT_CONFIGURED);
        assertTrue(r.passed());
        assertTrue(r.items().stream().anyMatch(i -> i.level() == Level.AVISO && i.message().contains("não configurado")));
    }

    @Test
    void missingContactFails() {
        OrgInfo noContact = new OrgInfo("[DEMO] FabLab", "FABLAB", "", null, "Mauá", "SP", 20, 7);
        Result r = PreVerificacao.run(noContact, List.of(GOOD_PRINTER), NOT_CONFIGURED);
        assertFalse(r.passed());
        assertTrue(r.items().stream().anyMatch(i -> i.level() == Level.FALHA && i.message().contains("e-mail")));
    }

    @Test
    void noPrinterFails() {
        assertFalse(PreVerificacao.run(COMPLETE_ORG, List.of(), NOT_CONFIGURED).passed());
    }

    @Test
    void inactivePrintersDoNotCount() {
        PrinterInfo inactive = new PrinterInfo("P1", "FDM", List.of("PLA"), new Volume(200, 200, 200), "INATIVA");
        assertFalse(PreVerificacao.run(COMPLETE_ORG, List.of(inactive), NOT_CONFIGURED).passed());
    }

    @Test
    void printerWithoutMaterialsFails() {
        PrinterInfo incomplete = new PrinterInfo("P2", "FDM", List.of(), null, "DISPONIVEL");
        Result r = PreVerificacao.run(COMPLETE_ORG, List.of(incomplete), NOT_CONFIGURED);
        assertFalse(r.passed());
        assertTrue(r.items().stream().anyMatch(i -> i.message().contains("P2")));
    }

    @Test
    void configuredTechnologyNotMetFails() {
        Requirements onlySla = new Requirements(List.of("SLA"), List.of(), null, 1);
        assertFalse(PreVerificacao.run(COMPLETE_ORG, List.of(GOOD_PRINTER), onlySla).passed());
    }

    @Test
    void configuredMaterialsAreCheckedAgainstAcceptedList() {
        Requirements petgOnly = new Requirements(List.of(), List.of("PETG"), null, 1);
        assertTrue(PreVerificacao.run(COMPLETE_ORG, List.of(GOOD_PRINTER), petgOnly).passed());
        Requirements tpuOnly = new Requirements(List.of(), List.of("TPU"), null, 1);
        assertFalse(PreVerificacao.run(COMPLETE_ORG, List.of(GOOD_PRINTER), tpuOnly).passed());
    }

    @Test
    void configuredMinimumVolumeIsChecked() {
        Requirements big = new Requirements(List.of(), List.of(), new Volume(300, 300, 300), 1);
        assertFalse(PreVerificacao.run(COMPLETE_ORG, List.of(GOOD_PRINTER), big).passed());
    }

    @Test
    void resultIsLabeledAsNotAnApproval() {
        assertTrue(PreVerificacao.DISCLAIMER.contains("não é aprovação"));
    }
}
