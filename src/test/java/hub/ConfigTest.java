package hub;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConfigTest {

    @Test
    void encryptionKeyIsRequired() {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> Config.from(Map.of("APP_ENV", "dev")).fieldCipher());
        assertTrue(e.getMessage().contains("DATA_ENCRYPTION_KEY"));
    }

    @Test
    void publicExampleKeyIsRefusedInProduction() {
        Map<String, String> example = Map.of("APP_ENV", "prod", "DATA_ENCRYPTION_KEY", Config.EXAMPLE_DATA_KEY);
        assertThrows(IllegalStateException.class, () -> Config.from(example).fieldCipher());
        assertNotNull(Config.from(Map.of("APP_ENV", "dev", "DATA_ENCRYPTION_KEY", Config.EXAMPLE_DATA_KEY)).fieldCipher());
    }
}
