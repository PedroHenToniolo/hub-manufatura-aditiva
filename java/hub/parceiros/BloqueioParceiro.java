package hub.parceiros;

import hub.autenticacao.Perfil;
import hub.autenticacao.UsuarioAtual;
import hub.banco.BancoDados;
import hub.comum.ExcecaoApi;
import org.bson.Document;

import static com.mongodb.client.model.Filters.eq;

/** Bloqueia, no servidor, as áreas do parceiro que dependem de credenciamento aprovado. */
public final class BloqueioParceiro {
    private BloqueioParceiro() {}

    /** Trabalhos: credenciamento aprovado, ou suspenso para concluir o que já foi aceito. */
    public static void requireJobsAccess(BancoDados db, UsuarioAtual user) {
        if (!user.has(Perfil.PARTNER)) return;
        Credenciamento.Status status = status(db, user);
        if (!Credenciamento.canWorkOnJobs(status)) throw restricted(status);
    }

    /** Convites para a equipe: só com credenciamento aprovado. */
    public static void requireApproved(BancoDados db, UsuarioAtual user) {
        Credenciamento.Status status = status(db, user);
        if (status != Credenciamento.Status.APROVADO) throw restricted(status);
    }

    private static Credenciamento.Status status(BancoDados db, UsuarioAtual user) {
        Document org = user.organizationId() == null ? null : db.organizations.find(eq("_id", user.organizationId()))
                .projection(new Document("accreditation.status", 1)).first();
        if (org == null || org.get("accreditation") == null) throw ExcecaoApi.forbidden();
        return Credenciamento.Status.valueOf(org.get("accreditation", Document.class).getString("status"));
    }

    private static ExcecaoApi restricted(Credenciamento.Status status) {
        return new ExcecaoApi(403, "ACCREDITATION_REQUIRED", Credenciamento.restrictionMessage(status));
    }
}
