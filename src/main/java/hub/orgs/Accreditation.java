package hub.orgs;

import hub.auth.CurrentUser;
import hub.auth.Permission;
import hub.common.ApiException;
import org.bson.types.ObjectId;

import java.util.EnumSet;
import java.util.Set;

import static hub.orgs.Accreditation.Status.*;

/** Ciclo de credenciamento de parceiros (docs/SPEC.md §3.1). */
public final class Accreditation {
    private Accreditation() {}

    public enum Status {
        EM_ANALISE("Em análise"), PENDENCIAS("Com pendências"), APROVADO("Aprovado"),
        REJEITADO("Rejeitado"), SUSPENSO("Suspenso");

        public final String label;
        Status(String label) { this.label = label; }
    }

    public enum Action {
        SUBMIT("Reenviar para análise", null, EM_ANALISE, PENDENCIAS),
        PENDENCY("Registrar pendência", Permission.ACCREDITATION_PENDENCY, PENDENCIAS, EM_ANALISE),
        APPROVE("Aprovar credenciamento", Permission.ACCREDITATION_DECIDE, APROVADO, EM_ANALISE),
        REJECT("Rejeitar", Permission.ACCREDITATION_DECIDE, REJEITADO, EM_ANALISE, PENDENCIAS),
        SUSPEND("Suspender", Permission.ACCREDITATION_DECIDE, SUSPENSO, APROVADO),
        REACTIVATE("Reativar", Permission.ACCREDITATION_DECIDE, APROVADO, SUSPENSO);

        public final String label;
        /** null = ação do próprio parceiro. */
        public final Permission permission;
        public final Status to;
        public final Set<Status> from;

        Action(String label, Permission permission, Status to, Status first, Status... rest) {
            this.label = label;
            this.permission = permission;
            this.to = to;
            this.from = EnumSet.of(first, rest);
        }

        public boolean requiresJustification() { return permission != null; }
    }

    public static Status authorize(Action action, Status current, CurrentUser user, ObjectId orgId, boolean precheckPassed) {
        boolean allowed = action.permission == null ? user.isPartnerOf(orgId) : action.permission.allows(user);
        if (!allowed) throw ApiException.forbidden();
        if (!action.from.contains(current)) {
            throw ApiException.conflict("Ação \"" + action.label + "\" não é permitida com credenciamento \"" + current.label + "\".");
        }
        if (action.to == APROVADO && !precheckPassed) {
            throw ApiException.rule("A pré-verificação automática mais recente tem falhas. Registre pendência para o parceiro corrigir.");
        }
        return action.to;
    }
}
