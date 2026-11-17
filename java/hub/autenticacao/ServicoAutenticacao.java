package hub.autenticacao;

import com.mongodb.client.model.Updates;
import hub.auditoria.Auditoria;
import hub.banco.BancoDados;
import hub.comum.ExcecaoApi;
import hub.comum.LimitadorTaxa;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Set;

import static com.mongodb.client.model.Filters.*;

public final class ServicoAutenticacao {
    public static final int MAX_FAILED_LOGINS = 5;
    public static final Duration LOCK_TIME = Duration.ofMinutes(15);
    public static final Duration RESET_TOKEN_TTL = Duration.ofMinutes(30);
    public static final Duration INVITE_TOKEN_TTL = Duration.ofHours(72);

    private static final SecureRandom RANDOM = new SecureRandom();
    private final BancoDados db;
    private final GeradorHashSenha hasher;
    private final Auditoria audit;
    private final EnviadorEmail mailer;
    private final Duration sessionTtl;
    private final String publicOrigin;
    private final String dummyHash;
    private final LimitadorTaxa failures = new LimitadorTaxa(MAX_FAILED_LOGINS, LOCK_TIME.toMillis(), Clock.systemUTC());

    public ServicoAutenticacao(BancoDados db, GeradorHashSenha hasher, Auditoria audit, EnviadorEmail mailer, Duration sessionTtl, String publicOrigin) {
        this.db = db;
        this.hasher = hasher;
        this.audit = audit;
        this.mailer = mailer;
        this.sessionTtl = sessionTtl;
        this.publicOrigin = publicOrigin;
        this.dummyHash = hasher.hash("valor-ficticio-para-tempo-constante-1");
    }

    public record Login(String token, UsuarioAtual user) {}

    /**
     * Falhas são contadas por (e-mail, cliente): bloqueia força bruta sem permitir que um terceiro
     * bloqueie a conta de outra pessoa, e responde igual para e-mail existente ou não.
     */
    public Login login(String email, String password, String client) {
        String failureKey = email + "|" + client;
        try {
            failures.ensureAllowed(failureKey);
        } catch (ExcecaoApi e) {
            audit.anonymous("LOGIN_BLOCKED", email, null);
            throw e;
        }
        Document user = db.users.find(eq("email", email)).first();
        boolean valid;
        if (user == null) {
            hasher.verify(password, dummyHash); // mesmo custo de tempo para e-mail inexistente
            valid = false;
        } else {
            valid = hasher.verify(password, user.getString("passwordHash"));
        }
        if (!valid) {
            failures.record(failureKey);
            audit.anonymous("LOGIN_FAILED", email, null);
            throw invalidCredentials();
        }
        // A situação da conta só é revelada a quem acertou a senha.
        if (!user.getBoolean("active", false)) {
            audit.anonymous("LOGIN_DISABLED_ACCOUNT", email, null);
            throw new ExcecaoApi(403, "ACCOUNT_DISABLED",
                    "Seu acesso está desativado. Fale com o administrador da plataforma ou com o gestor da sua organização.");
        }
        db.users.updateOne(eq("_id", user.getObjectId("_id")), Updates.set("lastLoginAt", new Date()));
        String token = randomToken();
        db.sessions.insertOne(new Document("_id", sha256(token)).append("userId", user.getObjectId("_id"))
                .append("createdAt", new Date()).append("expiresAt", Date.from(Instant.now().plus(sessionTtl))));
        UsuarioAtual current = toCurrentUser(user);
        audit.record(current, "LOGIN", "user", current.id(), null);
        return new Login(token, current);
    }

    /** Usuário da sessão, relido a cada requisição para refletir desativação e mudança de perfil. */
    public UsuarioAtual authenticate(String token) {
        if (token == null || token.length() > 100) return null;
        Document session = db.sessions.find(and(eq("_id", sha256(token)), gt("expiresAt", new Date()))).first();
        if (session == null) return null;
        Document user = db.users.find(eq("_id", session.getObjectId("userId"))).first();
        if (user == null || !user.getBoolean("active", false)) return null;
        return toCurrentUser(user);
    }

    public void logout(String token, UsuarioAtual user) {
        if (token != null) db.sessions.deleteOne(eq("_id", sha256(token)));
        if (user != null) audit.record(user, "LOGOUT", "user", user.id(), null);
    }

    /** Sempre responde igual, exista ou não a conta (não revela e-mails cadastrados). */
    public void requestReset(String email) {
        Document user = db.users.find(and(eq("email", email), eq("active", true))).first();
        audit.anonymous("PASSWORD_RESET_REQUESTED", email, null);
        if (user == null) return;
        String link = issueToken(user.getObjectId("_id"), "RESET", RESET_TOKEN_TTL, null);
        mailer.send(email, "Redefinição de senha no Elo3D",
                "Use o link abaixo em até 30 minutos para definir uma nova senha:\n" + link
                        + "\n\nSe você não pediu a redefinição, ignore esta mensagem.");
    }

    /**
     * Gera link de definição de senha (convite ou redefinição) e devolve a URL para exibição única.
     * @param issuedBy quem gerou o link fora do fluxo do próprio usuário (admin, gestor); fica na auditoria do uso.
     */
    public String issueToken(ObjectId userId, String purpose, Duration ttl, UsuarioAtual issuedBy) {
        String token = randomToken();
        db.resetTokens.insertOne(new Document("_id", sha256(token)).append("userId", userId).append("purpose", purpose)
                .append("issuedBy", issuedBy == null ? null : issuedBy.email())
                .append("createdAt", new Date()).append("expiresAt", Date.from(Instant.now().plus(ttl))));
        return publicOrigin + "/redefinir-senha.html#token=" + token;
    }

    public void resetPassword(String token, String newPassword) {
        String violation = GeradorHashSenha.policyViolation(newPassword);
        if (violation != null) throw ExcecaoApi.validation(java.util.Map.of("password", violation));
        Document t = db.resetTokens.findOneAndUpdate(
                and(eq("_id", sha256(token == null ? "" : token)), eq("usedAt", null), gt("expiresAt", new Date())),
                Updates.set("usedAt", new Date()));
        if (t == null) throw ExcecaoApi.rule("Link inválido, expirado ou já utilizado. Solicite um novo.");
        ObjectId userId = t.getObjectId("userId");
        setPassword(userId, newPassword);
        db.sessions.deleteMany(eq("userId", userId));
        db.resetTokens.deleteMany(eq("userId", userId));
        Document user = db.users.find(eq("_id", userId)).first();
        audit.record(user == null ? null : toCurrentUser(user), "PASSWORD_RESET", "user", userId,
                new Document("purpose", t.getString("purpose")).append("linkIssuedBy", t.getString("issuedBy")));
    }

    /** Troca a senha e encerra as demais sessões e links pendentes do usuário. */
    public void changePassword(UsuarioAtual user, String current, String newPassword, String currentToken) {
        Document stored = db.users.find(eq("_id", user.id())).first();
        if (stored == null || !hasher.verify(current, stored.getString("passwordHash"))) {
            throw ExcecaoApi.validation(java.util.Map.of("currentPassword", "Senha atual incorreta."));
        }
        String violation = GeradorHashSenha.policyViolation(newPassword);
        if (violation != null) throw ExcecaoApi.validation(java.util.Map.of("newPassword", violation));
        setPassword(user.id(), newPassword);
        db.sessions.deleteMany(and(eq("userId", user.id()), ne("_id", sha256(currentToken == null ? "" : currentToken))));
        db.resetTokens.deleteMany(eq("userId", user.id()));
        audit.record(user, "PASSWORD_CHANGED", "user", user.id(), null);
    }

    public void setPassword(ObjectId userId, String password) {
        db.users.updateOne(eq("_id", userId), Updates.set("passwordHash", hasher.hash(password)));
    }

    public String hash(String password) { return hasher.hash(password); }

    public static UsuarioAtual toCurrentUser(Document user) {
        Set<Perfil> roles = EnumSet.noneOf(Perfil.class);
        for (String r : user.getList("roles", String.class, java.util.List.of())) roles.add(Perfil.valueOf(r));
        return new UsuarioAtual(user.getObjectId("_id"), user.getString("email"), user.getString("name"), roles,
                user.getObjectId("organizationId"), user.getBoolean("orgManager", false));
    }

    private static ExcecaoApi invalidCredentials() {
        return new ExcecaoApi(401, "INVALID_CREDENTIALS", "E-mail ou senha inválidos.");
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
