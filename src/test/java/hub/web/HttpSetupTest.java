package hub.web;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HttpSetupTest {

    @Test
    void forwardedForIsIgnoredWithoutTrustedProxy() {
        assertEquals("10.0.0.5", HttpSetup.clientIp("10.0.0.5", "1.2.3.4", null));
    }

    @Test
    void forwardedForIsIgnoredWhenConnectionIsNotFromTheProxy() {
        assertEquals("203.0.113.9", HttpSetup.clientIp("203.0.113.9", "1.2.3.4", "10.0.0.1"));
    }

    @Test
    void lastHopIsUsedBehindTrustedProxy() {
        // O cliente pode forjar o início da lista; o último salto foi adicionado pelo proxy.
        assertEquals("198.51.100.7", HttpSetup.clientIp("10.0.0.1", "6.6.6.6, 198.51.100.7", "10.0.0.1"));
    }
}
