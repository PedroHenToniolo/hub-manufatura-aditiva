package hub.comum;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CorpoRequisicaoTeste {

    enum Prioridade { BAIXA, ALTA }

    @Test
    void readsTypedValues() {
        CorpoRequisicao b = CorpoRequisicao.parse("""
                {"title":"  Encaixe  ","quantity":2,"priority":"ALTA","dueDate":"2026-12-01","materials":["PLA","PETG"]}
                """);
        assertEquals("Encaixe", b.text("title", 1, 50));
        assertEquals(2, b.integer("quantity", 1, 10));
        assertEquals(Prioridade.ALTA, b.enumOf("priority", Prioridade.class));
        assertEquals(LocalDate.of(2026, 12, 1), b.date("dueDate"));
        assertEquals(List.of("PLA", "PETG"), b.textList("materials", 10, 20));
        b.validate();
    }

    @Test
    void operatorObjectInPlaceOfStringIsRejected() {
        CorpoRequisicao b = CorpoRequisicao.parse("{\"email\":{\"$ne\":null}}");
        assertNull(b.text("email", 1, 100));
        ExcecaoApi e = assertThrows(ExcecaoApi.class, b::validate);
        assertEquals(400, e.status());
        assertTrue(e.fields().containsKey("email"));
    }

    @Test
    void collectsAllFieldErrorsInPortuguese() {
        CorpoRequisicao b = CorpoRequisicao.parse("{\"quantity\":0,\"priority\":\"XYZ\"}");
        b.text("title", 1, 50);
        b.integer("quantity", 1, 10);
        b.enumOf("priority", Prioridade.class);
        ExcecaoApi e = assertThrows(ExcecaoApi.class, b::validate);
        assertEquals(3, e.fields().size());
        assertEquals("Campo obrigatório.", e.fields().get("title"));
    }

    @Test
    void enforcesMaximumLength() {
        CorpoRequisicao b = CorpoRequisicao.parse("{\"title\":\"abcdef\"}");
        b.text("title", 1, 3);
        assertThrows(ExcecaoApi.class, b::validate);
    }

    @Test
    void invalidJsonIsBadRequest() {
        assertEquals(400, assertThrows(ExcecaoApi.class, () -> CorpoRequisicao.parse("{nope")).status());
        assertEquals(400, assertThrows(ExcecaoApi.class, () -> CorpoRequisicao.parse("[1,2]")).status());
    }

    @Test
    void nestedObjectsReportPrefixedFields() {
        CorpoRequisicao b = CorpoRequisicao.parse("{\"contact\":{\"email\":\"invalido\"}}");
        b.child("contact").email("email", true);
        ExcecaoApi e = assertThrows(ExcecaoApi.class, b::validate);
        assertTrue(e.fields().containsKey("contact.email"));
    }

    @Test
    void optionalFieldsMayBeAbsent() {
        CorpoRequisicao b = CorpoRequisicao.parse("{}");
        assertNull(b.optText("notes", 10));
        assertNull(b.optInteger("x", 0, 5));
        assertNull(b.optDate("d"));
        assertEquals(List.of(), b.textList("materials", 5, 10));
        b.validate();
    }
}
