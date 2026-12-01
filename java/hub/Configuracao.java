package hub;

import hub.comum.CifraCampo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Configuração por variáveis de ambiente, com fallback para um arquivo .env local (nunca versionado). */
public record Configuracao(
        String env,
        int port,
        String mongoUri,
        String mongoDb,
        String publicOrigin,
        boolean cookieSecure,
        int sessionHours,
        int pbkdf2Iterations,
        long uploadMaxBytes,
        int authRateLimit,
        int registerRateLimit,
        String trustedProxy,
        boolean seedDemo,
        String demoPassword,
        String dataEncryptionKey,
        String bootstrapAdminEmail,
        String bootstrapAdminPassword,
        Path outboxDir) {

    /** Chave pública do .env.example: serve só para desenvolvimento e é recusada em produção. */
    public static final String EXAMPLE_DATA_KEY = "PguELT7nEjJF4FATZEoGHRB7BXdhC6zHZP4a/CA0g4o=";

    public boolean isDev() { return "dev".equals(env); }

    /** Cifra dos dados de contato (ADR-009). Sem chave a aplicação não inicia, para nunca gravar contato legível. */
    public CifraCampo fieldCipher() {
        if (dataEncryptionKey == null) {
            throw new IllegalStateException("Defina DATA_ENCRYPTION_KEY (32 bytes em Base64). Veja documentacao/OPERACAO.md.");
        }
        if ("prod".equals(env) && EXAMPLE_DATA_KEY.equals(dataEncryptionKey)) {
            throw new IllegalStateException("A DATA_ENCRYPTION_KEY de exemplo é pública e não pode ser usada em produção.");
        }
        return CifraCampo.fromBase64(dataEncryptionKey);
    }

    public static Configuracao load() {
        Map<String, String> values = new HashMap<>(readDotEnv(Path.of(".env")));
        values.putAll(System.getenv());
        return from(values);
    }

    public static Configuracao from(Map<String, String> v) {
        int port = Integer.parseInt(v.getOrDefault("PORT", "8080"));
        return new Configuracao(
                v.getOrDefault("APP_ENV", "prod"),
                port,
                v.getOrDefault("MONGO_URI", "mongodb://127.0.0.1:27017"),
                v.getOrDefault("MONGO_DB", "hub_aacd"),
                v.getOrDefault("PUBLIC_ORIGIN", "http://localhost:" + port),
                Boolean.parseBoolean(v.getOrDefault("COOKIE_SECURE", "true")),
                Integer.parseInt(v.getOrDefault("SESSION_HOURS", "8")),
                Integer.parseInt(v.getOrDefault("PBKDF2_ITERATIONS", "600000")),
                Long.parseLong(v.getOrDefault("UPLOAD_MAX_MB", "50")) * 1024 * 1024,
                Integer.parseInt(v.getOrDefault("AUTH_RATE_LIMIT", "10")),
                Integer.parseInt(v.getOrDefault("REGISTER_RATE_LIMIT", "5")),
                blankToNull(v.get("TRUSTED_PROXY")),
                Boolean.parseBoolean(v.getOrDefault("SEED_DEMO", "false")),
                v.get("DEMO_PASSWORD"),
                blankToNull(v.get("DATA_ENCRYPTION_KEY")),
                v.get("BOOTSTRAP_ADMIN_EMAIL"),
                v.get("BOOTSTRAP_ADMIN_PASSWORD"),
                Path.of(v.getOrDefault("OUTBOX_DIR", "data/outbox")));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.strip(); }

    static Map<String, String> readDotEnv(Path file) {
        Map<String, String> out = new HashMap<>();
        if (!Files.isRegularFile(file)) return out;
        try {
            for (String line : Files.readAllLines(file)) {
                if (line.startsWith("\uFEFF")) line = line.substring(1);
                String t = line.strip();
                int eq = t.indexOf('=');
                if (t.isEmpty() || t.startsWith("#") || eq < 1) continue;
                out.put(t.substring(0, eq).strip(), t.substring(eq + 1).strip());
            }
        } catch (IOException e) {
            throw new IllegalStateException("Não foi possível ler " + file, e);
        }
        return out;
    }
}
