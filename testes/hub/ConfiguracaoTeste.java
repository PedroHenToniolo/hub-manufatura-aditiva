package hub;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConfiguracaoTeste {

    @Test
    void readsTheFirstSettingOfUtf8FilesSavedWithBom(@TempDir Path dir) throws IOException {
        Path file = dir.resolve(".env");
        Files.writeString(file, "\uFEFFAPP_ENV=dev\r\nPORT=8081\r\n");
        Configuracao config = Configuracao.from(Configuracao.readDotEnv(file));
        assertTrue(config.isDev());
        assertEquals(8081, config.port());
    }

    @Test
    void encryptionKeyIsRequired() {
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> Configuracao.from(Map.of("APP_ENV", "dev")).fieldCipher());
        assertTrue(e.getMessage().contains("DATA_ENCRYPTION_KEY"));
    }

    @Test
    void publicExampleKeyIsRefusedInProduction() {
        Map<String, String> example = Map.of("APP_ENV", "prod", "DATA_ENCRYPTION_KEY", Configuracao.EXAMPLE_DATA_KEY);
        assertThrows(IllegalStateException.class, () -> Configuracao.from(example).fieldCipher());
        assertNotNull(Configuracao.from(Map.of("APP_ENV", "dev", "DATA_ENCRYPTION_KEY", Configuracao.EXAMPLE_DATA_KEY)).fieldCipher());
    }
}
