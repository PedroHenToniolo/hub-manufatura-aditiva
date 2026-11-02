package hub.common;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class FieldCipherTest {
    private static final String KEY = Base64.getEncoder().encodeToString("chave-de-teste-com-32-bytes-ok!!".getBytes());
    private final FieldCipher cipher = FieldCipher.fromBase64(KEY);

    @Test
    void roundTripKeepsTheValueAndHidesIt() {
        String sealed = cipher.encrypt("contact.phone", "(11) 99999-0000");
        assertTrue(sealed.startsWith(FieldCipher.PREFIX));
        assertFalse(sealed.contains("99999"));
        assertEquals("(11) 99999-0000", cipher.decrypt("contact.phone", sealed));
    }

    @Test
    void sameValueEncryptsDifferentlyEachTime() {
        assertNotEquals(cipher.encrypt("contact.name", "Maria"), cipher.encrypt("contact.name", "Maria"));
    }

    @Test
    void valueCopiedToAnotherFieldDoesNotOpen() {
        String sealed = cipher.encrypt("contact.phone", "(11) 99999-0000");
        assertThrows(IllegalStateException.class, () -> cipher.decrypt("contact.name", sealed));
    }

    @Test
    void tamperedValueOrOtherKeyDoesNotOpen() {
        String sealed = cipher.encrypt("contact.name", "Maria");
        byte[] raw = Base64.getDecoder().decode(sealed.substring(FieldCipher.PREFIX.length()));
        raw[raw.length - 1] ^= 1;
        String tampered = FieldCipher.PREFIX + Base64.getEncoder().encodeToString(raw);
        assertThrows(IllegalStateException.class, () -> cipher.decrypt("contact.name", tampered));
        FieldCipher other = FieldCipher.fromBase64(Base64.getEncoder().encodeToString("outra-chave-de-teste-32-bytes-!!".getBytes()));
        assertThrows(IllegalStateException.class, () -> other.decrypt("contact.name", sealed));
    }

    @Test
    void nullAndLegacyPlainValuesPassThrough() {
        assertNull(cipher.encrypt("contact.phone", null));
        assertNull(cipher.decrypt("contact.phone", null));
        assertEquals("valor antigo", cipher.decrypt("contact.phone", "valor antigo"));
    }

    @Test
    void keyMustBe32BytesInBase64() {
        assertThrows(IllegalArgumentException.class, () -> FieldCipher.fromBase64(Base64.getEncoder().encodeToString(new byte[16])));
        assertThrows(IllegalArgumentException.class, () -> FieldCipher.fromBase64("não é base64"));
    }
}
