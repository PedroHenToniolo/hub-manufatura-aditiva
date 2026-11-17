package hub.common;

import org.bson.types.ObjectId;

public final class Ids {
    private Ids() {}

    /** Identificador inválido é tratado como inexistente (404), sem detalhar o motivo. */
    public static ObjectId parse(String raw, String what) {
        if (raw == null || !ObjectId.isValid(raw)) throw ApiException.notFound(what);
        return new ObjectId(raw);
    }
}
