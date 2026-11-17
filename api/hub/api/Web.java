package hub.api;

import hub.arquivos.ArmazenamentoArquivos;
import hub.autenticacao.UsuarioAtual;
import hub.comum.CorpoRequisicao;
import hub.comum.ExcecaoApi;
import hub.comum.Identificadores;
import hub.comum.Json;
import hub.comum.Pagina;
import io.javalin.http.Context;
import io.javalin.http.UploadedFile;
import org.bson.types.ObjectId;

/** Utilitários finos para os handlers HTTP. */
public final class Web {
    private Web() {}

    static final String USER_ATTR = "currentUser";
    static final String TOKEN_ATTR = "sessionToken";

    public static UsuarioAtual user(Context ctx) {
        UsuarioAtual u = ctx.attribute(USER_ATTR);
        if (u == null) throw ExcecaoApi.unauthorized();
        return u;
    }

    public static UsuarioAtual userOrNull(Context ctx) { return ctx.attribute(USER_ATTR); }

    public static String sessionToken(Context ctx) { return ctx.attribute(TOKEN_ATTR); }

    public static CorpoRequisicao body(Context ctx) { return CorpoRequisicao.parse(ctx.body()); }

    public static ObjectId id(Context ctx, String param, String what) { return Identificadores.parse(ctx.pathParam(param), what); }

    public static Pagina page(Context ctx) { return Pagina.of(ctx.queryParam("page"), ctx.queryParam("size")); }

    /** Parâmetro de consulta opcional, limitado a texto curto. */
    public static String query(Context ctx, String name) {
        String v = ctx.queryParam(name);
        if (v == null || v.isBlank()) return null;
        if (v.length() > 100) throw ExcecaoApi.badRequest("Parâmetro " + name + " muito longo.");
        return v.strip();
    }

    public static <E extends Enum<E>> E queryEnum(Context ctx, String name, Class<E> type) {
        String v = query(ctx, name);
        if (v == null) return null;
        for (E e : type.getEnumConstants()) if (e.name().equals(v)) return e;
        throw ExcecaoApi.badRequest("Valor inválido para " + name + ".");
    }

    public static void json(Context ctx, Object value) { ctx.json(Json.api(value)); }

    public static void created(Context ctx, Object value) {
        ctx.status(201);
        json(ctx, value);
    }

    public static ArmazenamentoArquivos.Incoming upload(Context ctx) {
        UploadedFile f;
        try {
            f = ctx.uploadedFile("file");
        } catch (IllegalStateException e) {
            // Jetty sinaliza estouro do limite de multipart com IllegalStateException.
            throw new ExcecaoApi(413, "TOO_LARGE", "Arquivo maior que o limite permitido.");
        }
        if (f == null) throw ExcecaoApi.badRequest("Envie o arquivo no campo \"file\".");
        return new ArmazenamentoArquivos.Incoming(f.filename(), f.size(), f.content());
    }

    public static String formField(Context ctx, String name, int max) {
        String v = ctx.formParam(name);
        if (v == null || v.isBlank()) return null;
        if (v.length() > max) throw ExcecaoApi.validation(java.util.Map.of(name, "Máximo de " + max + " caracteres."));
        return v.strip();
    }
}
