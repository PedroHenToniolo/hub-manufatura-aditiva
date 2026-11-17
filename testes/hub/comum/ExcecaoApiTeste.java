package hub.comum;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExcecaoApiTeste {

    @Test
    void notFoundAgreesInGenderWithTheResource() {
        assertEquals("Demanda não encontrada.", ExcecaoApi.notFound("Demanda").getMessage());
        assertEquals("Versão do protocolo não encontrada.", ExcecaoApi.notFound("Versão do protocolo").getMessage());
        assertEquals("Arquivo não encontrado.", ExcecaoApi.notFound("Arquivo").getMessage());
        assertEquals("Usuário não encontrado.", ExcecaoApi.notFound("Usuário").getMessage());
    }
}
