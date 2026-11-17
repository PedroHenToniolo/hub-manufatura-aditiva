package hub.comum;

import org.bson.types.ObjectId;

public final class Identificadores {
    private Identificadores() {}

    /** Identificador inválido é tratado como inexistente (404), sem detalhar o motivo. */
    public static ObjectId parse(String raw, String what) {
        if (raw == null || !ObjectId.isValid(raw)) throw ExcecaoApi.notFound(what);
        return new ObjectId(raw);
    }
}
