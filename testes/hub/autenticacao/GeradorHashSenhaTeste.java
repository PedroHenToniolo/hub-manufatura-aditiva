package hub.autenticacao;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GeradorHashSenhaTeste {

    final GeradorHashSenha hasher = new GeradorHashSenha(1000);

    @Test
    void verifiesTheOriginalPasswordOnly() {
        String hash = hasher.hash("senha-forte-123");
        assertTrue(hasher.verify("senha-forte-123", hash));
        assertFalse(hasher.verify("senha-forte-124", hash));
    }

    @Test
    void hashIsSaltedAndDoesNotContainThePassword() {
        String a = hasher.hash("senha-forte-123");
        String b = hasher.hash("senha-forte-123");
        assertNotEquals(a, b);
        assertFalse(a.contains("senha"));
        assertTrue(a.startsWith("pbkdf2-sha256$1000$"));
    }

    @Test
    void storedIterationCountIsHonoredAfterConfigChange() {
        String old = new GeradorHashSenha(1000).hash("senha-forte-123");
        assertTrue(new GeradorHashSenha(5000).verify("senha-forte-123", old));
    }

    @Test
    void malformedHashNeverVerifies() {
        assertFalse(hasher.verify("x", "lixo"));
        assertFalse(hasher.verify("x", null));
    }

    @Test
    void policyRequiresLengthAndVariety() {
        assertNotNull(GeradorHashSenha.policyViolation("curta1"));
        assertNotNull(GeradorHashSenha.policyViolation("somenteletrasaqui"));
        assertNull(GeradorHashSenha.policyViolation("Senha-forte-2026"));
    }
}
