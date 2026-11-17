package hub.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApiExceptionTest {

    @Test
    void notFoundAgreesInGenderWithTheResource() {
        assertEquals("Demanda não encontrada.", ApiException.notFound("Demanda").getMessage());
        assertEquals("Versão do protocolo não encontrada.", ApiException.notFound("Versão do protocolo").getMessage());
        assertEquals("Arquivo não encontrado.", ApiException.notFound("Arquivo").getMessage());
        assertEquals("Usuário não encontrado.", ApiException.notFound("Usuário").getMessage());
    }
}
