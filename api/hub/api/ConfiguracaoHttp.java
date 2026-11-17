package hub.api;

import com.mongodb.MongoWriteException;
import hub.autenticacao.ServicoAutenticacao;
import hub.autenticacao.UsuarioAtual;
import hub.comum.ContextoRequisicao;
import hub.comum.ExcecaoApi;
import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.HandlerType;
import io.javalin.http.HttpResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Filtros transversais: identificação da requisição, cabeçalhos de segurança, CSRF, sessão, erros e log. */
public final class ConfiguracaoHttp {
    private static final Logger LOG = LoggerFactory.getLogger("hub.http");
    public static final String SESSION_COOKIE = "hub_session";
    public static final String CSRF_HEADER = "X-Requested-With";
    public static final String CSRF_VALUE = "hub";
    private static final Set<HandlerType> UNSAFE = Set.of(HandlerType.POST, HandlerType.PUT, HandlerType.PATCH, HandlerType.DELETE);

    /** Também aplicados aos arquivos estáticos. */
    public static final Map<String, String> SECURITY_HEADERS = Map.of(
            "Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
                    + "connect-src 'self'; font-src 'self'; object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'",
            "X-Content-Type-Options", "nosniff",
            "X-Frame-Options", "DENY",
            "Referrer-Policy", "no-referrer",
            "Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()",
            "Cross-Origin-Opener-Policy", "same-origin");

    private ConfiguracaoHttp() {}

    /**
     * @param trustedProxy IP do proxy reverso; só dele aceitamos X-Forwarded-For (null = sem proxy, "*" = qualquer)
     * @param hsts envia Strict-Transport-Security (quando servido por HTTPS)
     */
    public static void install(Javalin app, ServicoAutenticacao auth, String publicOrigin, String trustedProxy, boolean hsts) {
        app.before(ctx -> {
            String requestId = UUID.randomUUID().toString().substring(0, 8);
            ContextoRequisicao.set(requestId, clientIp(ctx.req().getRemoteAddr(), ctx.header("X-Forwarded-For"), trustedProxy));
            ctx.attribute("startNanos", System.nanoTime());
            ctx.header("X-Request-Id", requestId);
            SECURITY_HEADERS.forEach(ctx::header);
            if (hsts) ctx.header("Strict-Transport-Security", "max-age=31536000");
            if (!ctx.path().startsWith("/api/")) return;
            ctx.header("Cache-Control", "no-store");
            if (UNSAFE.contains(ctx.method())) checkCsrf(ctx, publicOrigin);
            String token = ctx.cookie(SESSION_COOKIE);
            UsuarioAtual user = auth.authenticate(token);
            if (user != null) {
                ctx.attribute(Web.USER_ATTR, user);
                ctx.attribute(Web.TOKEN_ATTR, token);
            }
        });

        app.after(ctx -> {
            Long start = ctx.attribute("startNanos");
            if (ctx.path().startsWith("/api/")) {
                long ms = start == null ? -1 : (System.nanoTime() - start) / 1_000_000;
                LOG.info("{} {} {} {}ms req={}", ctx.method(), ctx.path(), ctx.statusCode(), ms, ContextoRequisicao.requestId());
            }
            ContextoRequisicao.clear();
        });

        app.exception(ExcecaoApi.class, (e, ctx) -> error(ctx, e.status(), e.code(), e.getMessage(), e.fields()));
        app.exception(MongoWriteException.class, (e, ctx) -> {
            if (e.getError().getCode() == 11000) error(ctx, 409, "CONFLICT", "Já existe um registro com esses dados.", Map.of());
            else unexpected(ctx, e);
        });
        app.exception(HttpResponseException.class, (e, ctx) -> {
            String message = e.getStatus() == 413 ? "O arquivo ou os dados enviados passam do limite permitido." : e.getMessage();
            error(ctx, e.getStatus(), "HTTP_" + e.getStatus(), message, Map.of());
        });
        app.exception(Exception.class, (e, ctx) -> unexpected(ctx, e));
        app.error(404, ctx -> {
            if (ctx.path().startsWith("/api/") && ctx.result() == null) {
                error(ctx, 404, "NOT_FOUND", "Endereço da API não encontrado.", Map.of());
            }
        });
    }

    /**
     * IP do cliente: o último salto de X-Forwarded-For quando a conexão vem do proxy confiável.
     * "*" confia em qualquer origem da conexão: só para plataformas que reescrevem o cabeçalho (Vercel).
     */
    static String clientIp(String remoteAddr, String forwardedFor, String trustedProxy) {
        boolean fromProxy = "*".equals(trustedProxy) || (trustedProxy != null && trustedProxy.equals(remoteAddr));
        if (!fromProxy || forwardedFor == null || forwardedFor.isBlank()) {
            return remoteAddr;
        }
        String[] hops = forwardedFor.split(",");
        String last = hops[hops.length - 1].strip();
        return last.isEmpty() ? remoteAddr : last;
    }

    public static void setSessionCookie(Context ctx, String token, boolean secure, int hours) {
        ctx.res().addHeader("Set-Cookie", SESSION_COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Strict; Max-Age="
                + hours * 3600 + (secure ? "; Secure" : ""));
    }

    public static void clearSessionCookie(Context ctx, boolean secure) {
        ctx.res().addHeader("Set-Cookie", SESSION_COOKIE + "=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0" + (secure ? "; Secure" : ""));
    }

    /** Cabeçalho próprio (não enviável por outro site sem CORS) + Origin, quando presente, igual ao da aplicação. */
    private static void checkCsrf(Context ctx, String publicOrigin) {
        if (!CSRF_VALUE.equals(ctx.header(CSRF_HEADER))) {
            throw new ExcecaoApi(403, "CSRF", "Requisição recusada por segurança. Recarregue a página e tente de novo.");
        }
        String origin = ctx.header("Origin");
        if (origin != null && !origin.equals(publicOrigin) && !origin.equals(ctx.scheme() + "://" + ctx.host())) {
            throw new ExcecaoApi(403, "CSRF", "Requisição recusada: ela veio de um endereço diferente do da plataforma.");
        }
    }

    private static void error(Context ctx, int status, String code, String message, Map<String, String> fields) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", message);
        body.put("fields", fields);
        body.put("requestId", ContextoRequisicao.requestId());
        ctx.status(status).json(Map.of("error", body));
    }

    private static void unexpected(Context ctx, Exception e) {
        LOG.error("Erro inesperado req={} {} {}", ContextoRequisicao.requestId(), ctx.method(), ctx.path(), e);
        error(ctx, 500, "INTERNAL", "Ocorreu um erro no servidor. Tente de novo; se continuar, informe o código "
                + ContextoRequisicao.requestId() + " ao administrador da plataforma.", Map.of());
    }
}
