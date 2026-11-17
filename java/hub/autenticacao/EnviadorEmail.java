package hub.autenticacao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

/**
 * Envio de mensagens. Não há servidor de e-mail configurado (SPEC A5): em desenvolvimento a
 * mensagem é gravada em arquivo na caixa de saída local; fora de dev ela não é enviada e o
 * administrador deve gerar o link pela tela de usuários. O conteúdo nunca vai para o log.
 */
public final class EnviadorEmail {
    private static final Logger LOG = LoggerFactory.getLogger(EnviadorEmail.class);
    private final Path outboxDir;

    /** @param outboxDir pasta da caixa de saída; null desativa a gravação. */
    public EnviadorEmail(Path outboxDir) { this.outboxDir = outboxDir; }

    public boolean send(String to, String subject, String body) {
        if (outboxDir == null) {
            LOG.warn("Envio de e-mail não configurado: mensagem \"{}\" não foi enviada.", subject);
            return false;
        }
        try {
            Files.createDirectories(outboxDir);
            String content = "Para: " + to + "\nAssunto: " + subject + "\nData: " + Instant.now() + "\n\n" + body + "\n";
            Files.writeString(outboxDir.resolve(Instant.now().toEpochMilli() + "-" + UUID.randomUUID() + ".txt"),
                    content, StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            LOG.error("Falha ao gravar mensagem na caixa de saída local", e);
            return false;
        }
    }
}
