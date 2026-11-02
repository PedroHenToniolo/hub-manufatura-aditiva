package hub.common;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Criptografia AES-256-GCM de campos pessoais que o sistema não pesquisa (ADR-009).
 * Valor gravado: "enc:v1:" + Base64(IV de 12 bytes + texto cifrado com a etiqueta de autenticação).
 * O nome do campo entra como dado associado: um valor copiado para outro campo não abre.
 */
public final class FieldCipher {
    public static final String PREFIX = "enc:v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public FieldCipher(byte[] key) {
        if (key == null || key.length != 32) throw new IllegalArgumentException("A chave deve ter 32 bytes (AES-256).");
        this.key = new SecretKeySpec(key, "AES");
    }

    public static FieldCipher fromBase64(String base64) {
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("A chave deve estar em Base64.", e);
        }
        return new FieldCipher(raw);
    }

    public static boolean isSealed(String value) { return value != null && value.startsWith(PREFIX); }

    /** Cifra o valor; null continua null. */
    public String encrypt(String field, String plain) {
        if (plain == null) return null;
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            byte[] sealed = cipher(Cipher.ENCRYPT_MODE, iv, field).doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(ByteBuffer.allocate(IV_BYTES + sealed.length).put(iv).put(sealed).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Falha ao criptografar " + field + ".", e);
        }
    }

    /** Abre um valor cifrado. Valores sem o prefixo, gravados antes da criptografia, voltam como estão. */
    public String decrypt(String field, String stored) {
        if (!isSealed(stored)) return stored;
        try {
            byte[] raw = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            if (raw.length <= IV_BYTES) throw new GeneralSecurityException("valor curto demais");
            byte[] plain = cipher(Cipher.DECRYPT_MODE, Arrays.copyOf(raw, IV_BYTES), field).doFinal(raw, IV_BYTES, raw.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Não foi possível abrir " + field + ": chave diferente ou valor alterado.", e);
        }
    }

    private Cipher cipher(int mode, byte[] iv, String field) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
        c.updateAAD(field.getBytes(StandardCharsets.UTF_8));
        return c;
    }
}
