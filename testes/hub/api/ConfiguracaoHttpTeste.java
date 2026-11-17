package hub.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConfiguracaoHttpTeste {

    @Test
    void forwardedForIsIgnoredWithoutTrustedProxy() {
        assertEquals("10.0.0.5", ConfiguracaoHttp.clientIp("10.0.0.5", "1.2.3.4", null));
    }

    @Test
    void forwardedForIsIgnoredWhenConnectionIsNotFromTheProxy() {
        assertEquals("203.0.113.9", ConfiguracaoHttp.clientIp("203.0.113.9", "1.2.3.4", "10.0.0.1"));
    }

    @Test
    void lastHopIsUsedBehindTrustedProxy() {
        // O cliente pode forjar o início da lista; o último salto foi adicionado pelo proxy.
        assertEquals("198.51.100.7", ConfiguracaoHttp.clientIp("10.0.0.1", "6.6.6.6, 198.51.100.7", "10.0.0.1"));
    }

    @Test
    void wildcardTrustsForwardedForFromAnyAddress() {
        // Plataformas como o Vercel reescrevem o X-Forwarded-For e chegam por endereços internos variáveis.
        assertEquals("198.51.100.7", ConfiguracaoHttp.clientIp("169.254.3.10", "198.51.100.7", "*"));
        assertEquals("198.51.100.7", ConfiguracaoHttp.clientIp("169.254.9.20", "6.6.6.6, 198.51.100.7", "*"));
    }

    @Test
    void wildcardFallsBackToConnectionAddressWithoutHeader() {
        assertEquals("169.254.3.10", ConfiguracaoHttp.clientIp("169.254.3.10", null, "*"));
        assertEquals("169.254.3.10", ConfiguracaoHttp.clientIp("169.254.3.10", " ", "*"));
    }
}
