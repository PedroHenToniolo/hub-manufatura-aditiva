package hub.common;

import hub.orgs.Precheck;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PluralTest {
    @Test
    void oneIsSingularAndOtherCountsArePlural() {
        assertEquals("1 dia", Plural.of(1, "dia", "dias"));
        assertEquals("0 dias", Plural.of(0, "dia", "dias"));
        assertEquals("3 dias", Plural.of(3, "dia", "dias"));
    }

    @Test
    void precheckMessageAgreesWithThePrinterCount() {
        var org = new Precheck.OrgInfo("Org", "UNIVERSIDADE", "Ana", "ana@x.org", "Mauá", "SP", 10, 5);
        var printer = new Precheck.PrinterInfo("P1", "FDM", List.of("PLA"), null, "DISPONIVEL");
        var req = new Precheck.Requirements(List.of(), List.of(), null, 1);

        String one = Precheck.run(org, List.of(printer), req).items().get(2).message();
        String two = Precheck.run(org, List.of(printer, printer), req).items().get(2).message();

        assertEquals("1 impressora ativa cadastrada.", one);
        assertEquals("2 impressoras ativas cadastradas.", two);
    }
}
