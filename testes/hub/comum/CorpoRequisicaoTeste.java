package hub.common;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BodyTest {

    enum Prioridade { BAIXA, ALTA }

    @Test
    void readsTypedValues() {
        Body b = Body.parse("""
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
        Body b = Body.parse("{\"email\":{\"$ne\":null}}");
        assertNull(b.text("email", 1, 100));
        ApiException e = assertThrows(ApiException.class, b::validate);
        assertEquals(400, e.status());
        assertTrue(e.fields().containsKey("email"));
    }

    @Test
    void collectsAllFieldErrorsInPortuguese() {
        Body b = Body.parse("{\"quantity\":0,\"priority\":\"XYZ\"}");
        b.text("title", 1, 50);
        b.integer("quantity", 1, 10);
        b.enumOf("priority", Prioridade.class);
        ApiException e = assertThrows(ApiException.class, b::validate);
        assertEquals(3, e.fields().size());
        assertEquals("Campo obrigatório.", e.fields().get("title"));
    }

    @Test
    void enforcesMaximumLength() {
        Body b = Body.parse("{\"title\":\"abcdef\"}");
        b.text("title", 1, 3);
        assertThrows(ApiException.class, b::validate);
    }

    @Test
    void invalidJsonIsBadRequest() {
        assertEquals(400, assertThrows(ApiException.class, () -> Body.parse("{nope")).status());
        assertEquals(400, assertThrows(ApiException.class, () -> Body.parse("[1,2]")).status());
    }

    @Test
    void nestedObjectsReportPrefixedFields() {
        Body b = Body.parse("{\"contact\":{\"email\":\"invalido\"}}");
        b.child("contact").email("email", true);
        ApiException e = assertThrows(ApiException.class, b::validate);
        assertTrue(e.fields().containsKey("contact.email"));
    }

    @Test
    void optionalFieldsMayBeAbsent() {
        Body b = Body.parse("{}");
        assertNull(b.optText("notes", 10));
        assertNull(b.optInteger("x", 0, 5));
        assertNull(b.optDate("d"));
        assertEquals(List.of(), b.textList("materials", 5, 10));
        b.validate();
    }
}
