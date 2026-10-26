package hub.audit;

import hub.auth.CurrentUser;
import hub.common.Db;
import hub.common.Json;
import hub.common.Page;
import hub.common.RequestContext;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.descending;

/** Trilha de auditoria somente-acréscimo. Nunca registra senhas, tokens ou conteúdo de arquivos. */
public final class Audit {
    private final Db db;

    public Audit(Db db) { this.db = db; }

    public void record(CurrentUser actor, String action, String entityType, ObjectId entityId, Document details) {
        db.audit.insertOne(new Document("at", new Date())
                .append("actorId", actor == null ? null : actor.id())
                .append("actorEmail", actor == null ? null : actor.email())
                .append("action", action)
                .append("entityType", entityType)
                .append("entityId", entityId)
                .append("details", details == null ? new Document() : details)
                .append("ip", RequestContext.ip())
                .append("requestId", RequestContext.requestId()));
    }

    /** Evento sem usuário autenticado (ex.: falha de login), identificado só pelo e-mail informado. */
    public void anonymous(String action, String email, Document details) {
        db.audit.insertOne(new Document("at", new Date())
                .append("actorEmail", email)
                .append("action", action)
                .append("details", details == null ? new Document() : details)
                .append("ip", RequestContext.ip())
                .append("requestId", RequestContext.requestId()));
    }

    public Document list(String action, String entityType, String actorEmail, LocalDate from, LocalDate to, Page page) {
        List<Bson> f = new ArrayList<>();
        if (action != null) f.add(eq("action", action));
        if (entityType != null) f.add(eq("entityType", entityType));
        if (actorEmail != null) f.add(eq("actorEmail", actorEmail.toLowerCase()));
        if (from != null) f.add(gte("at", Date.from(from.atStartOfDay().toInstant(ZoneOffset.UTC))));
        if (to != null) f.add(lt("at", Date.from(to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC))));
        Bson filter = f.isEmpty() ? new Document() : and(f);
        return page.query(db.audit, filter, descending("at"), null, Json::api);
    }
}
