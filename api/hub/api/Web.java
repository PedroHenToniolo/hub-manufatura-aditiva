package hub.web;

import hub.auth.CurrentUser;
import hub.common.ApiException;
import hub.common.Body;
import hub.common.Ids;
import hub.common.Json;
import hub.common.Page;
import hub.files.FileStore;
import io.javalin.http.Context;
import io.javalin.http.UploadedFile;
import org.bson.types.ObjectId;

/** Utilitários finos para os handlers HTTP. */
public final class Web {
    private Web() {}

    static final String USER_ATTR = "currentUser";
    static final String TOKEN_ATTR = "sessionToken";

    public static CurrentUser user(Context ctx) {
        CurrentUser u = ctx.attribute(USER_ATTR);
        if (u == null) throw ApiException.unauthorized();
        return u;
    }

    public static CurrentUser userOrNull(Context ctx) { return ctx.attribute(USER_ATTR); }

    public static String sessionToken(Context ctx) { return ctx.attribute(TOKEN_ATTR); }

    public static Body body(Context ctx) { return Body.parse(ctx.body()); }

    public static ObjectId id(Context ctx, String param, String what) { return Ids.parse(ctx.pathParam(param), what); }

    public static Page page(Context ctx) { return Page.of(ctx.queryParam("page"), ctx.queryParam("size")); }

    /** Parâmetro de consulta opcional, limitado a texto curto. */
    public static String query(Context ctx, String name) {
        String v = ctx.queryParam(name);
        if (v == null || v.isBlank()) return null;
        if (v.length() > 100) throw ApiException.badRequest("Parâmetro " + name + " muito longo.");
        return v.strip();
    }

    public static <E extends Enum<E>> E queryEnum(Context ctx, String name, Class<E> type) {
        String v = query(ctx, name);
        if (v == null) return null;
        for (E e : type.getEnumConstants()) if (e.name().equals(v)) return e;
        throw ApiException.badRequest("Valor inválido para " + name + ".");
    }

    public static void json(Context ctx, Object value) { ctx.json(Json.api(value)); }

    public static void created(Context ctx, Object value) {
        ctx.status(201);
        json(ctx, value);
    }

    public static FileStore.Incoming upload(Context ctx) {
        UploadedFile f;
        try {
            f = ctx.uploadedFile("file");
        } catch (IllegalStateException e) {
            // Jetty sinaliza estouro do limite de multipart com IllegalStateException.
            throw new ApiException(413, "TOO_LARGE", "Arquivo maior que o limite permitido.");
        }
        if (f == null) throw ApiException.badRequest("Envie o arquivo no campo \"file\".");
        return new FileStore.Incoming(f.filename(), f.size(), f.content());
    }

    public static String formField(Context ctx, String name, int max) {
        String v = ctx.formParam(name);
        if (v == null || v.isBlank()) return null;
        if (v.length() > max) throw ApiException.validation(java.util.Map.of(name, "Máximo de " + max + " caracteres."));
        return v.strip();
    }
}
