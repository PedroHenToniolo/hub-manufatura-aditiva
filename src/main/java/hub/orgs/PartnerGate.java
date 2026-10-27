package hub.orgs;

import hub.auth.CurrentUser;
import hub.auth.Role;
import hub.common.ApiException;
import hub.common.Db;
import org.bson.Document;

import static com.mongodb.client.model.Filters.eq;

/** Bloqueia, no servidor, as áreas do parceiro que dependem de credenciamento aprovado. */
public final class PartnerGate {
    private PartnerGate() {}

    /** Trabalhos: credenciamento aprovado, ou suspenso para concluir o que já foi aceito. */
    public static void requireJobsAccess(Db db, CurrentUser user) {
        if (!user.has(Role.PARTNER)) return;
        Accreditation.Status status = status(db, user);
        if (!Accreditation.canWorkOnJobs(status)) throw restricted(status);
    }

    /** Convites para a equipe: só com credenciamento aprovado. */
    public static void requireApproved(Db db, CurrentUser user) {
        Accreditation.Status status = status(db, user);
        if (status != Accreditation.Status.APROVADO) throw restricted(status);
    }

    private static Accreditation.Status status(Db db, CurrentUser user) {
        Document org = user.organizationId() == null ? null : db.organizations.find(eq("_id", user.organizationId()))
                .projection(new Document("accreditation.status", 1)).first();
        if (org == null || org.get("accreditation") == null) throw ApiException.forbidden();
        return Accreditation.Status.valueOf(org.get("accreditation", Document.class).getString("status"));
    }

    private static ApiException restricted(Accreditation.Status status) {
        return new ApiException(403, "ACCREDITATION_REQUIRED", Accreditation.restrictionMessage(status));
    }
}
