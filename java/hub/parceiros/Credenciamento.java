package hub.parceiros;

import hub.autenticacao.Permissao;
import hub.autenticacao.UsuarioAtual;
import hub.comum.ExcecaoApi;
import org.bson.types.ObjectId;

import java.util.EnumSet;
import java.util.Set;

import static hub.parceiros.Credenciamento.Status.*;

/** Ciclo de credenciamento de parceiros (documentacao/ESPECIFICACAO.md §3.1). */
public final class Credenciamento {
    private Credenciamento() {}

    public enum Status {
        EM_ANALISE("Em análise"), PENDENCIAS("Com pendências"), APROVADO("Aprovado"),
        REJEITADO("Rejeitado"), SUSPENSO("Suspenso");

        public final String label;
        Status(String label) { this.label = label; }
    }

    public enum Action {
        SUBMIT("Reenviar para análise", null, EM_ANALISE, PENDENCIAS),
        PENDENCY("Registrar pendência", Permissao.ACCREDITATION_PENDENCY, PENDENCIAS, EM_ANALISE),
        APPROVE("Aprovar credenciamento", Permissao.ACCREDITATION_DECIDE, APROVADO, EM_ANALISE),
        REJECT("Rejeitar", Permissao.ACCREDITATION_DECIDE, REJEITADO, EM_ANALISE, PENDENCIAS),
        SUSPEND("Suspender", Permissao.ACCREDITATION_DECIDE, SUSPENSO, APROVADO),
        REACTIVATE("Reativar", Permissao.ACCREDITATION_DECIDE, APROVADO, SUSPENSO);

        public final String label;
        /** null = ação do próprio parceiro. */
        public final Permissao permission;
        public final Status to;
        public final Set<Status> from;

        Action(String label, Permissao permission, Status to, Status first, Status... rest) {
            this.label = label;
            this.permission = permission;
            this.to = to;
            this.from = EnumSet.of(first, rest);
        }

        public boolean requiresJustification() { return permission != null; }
    }

    /** Suspensa não recebe trabalho novo, mas conclui ou devolve o que já aceitou. */
    public static boolean canWorkOnJobs(Status status) {
        return status == APROVADO || status == SUSPENSO;
    }

    /** O que o parceiro vê ao tentar usar uma área que depende de credenciamento aprovado. */
    public static String restrictionMessage(Status status) {
        return switch (status) {
            case EM_ANALISE -> "Seu cadastro aguarda a aprovação da AACD. Trabalhos e convites para a equipe ficam disponíveis depois que o credenciamento for aprovado.";
            case PENDENCIAS -> "Seu credenciamento tem pendências. Corrija os itens indicados em Organização e equipe e reenvie para análise.";
            case REJEITADO -> "O credenciamento da sua organização não foi aprovado. Veja a justificativa em Organização e equipe ou fale com a AACD.";
            case SUSPENSO -> "O credenciamento da sua organização está suspenso. Você pode concluir ou devolver trabalhos já aceitos, mas não recebe novos nem pode convidar integrantes.";
            case APROVADO -> "";
        };
    }

    public static Status authorize(Action action, Status current, UsuarioAtual user, ObjectId orgId, boolean precheckPassed) {
        boolean allowed = action.permission == null ? user.isPartnerOf(orgId) : action.permission.allows(user);
        if (!allowed) throw ExcecaoApi.forbidden();
        if (!action.from.contains(current)) {
            throw ExcecaoApi.conflict("Ação \"" + action.label + "\" não é permitida com credenciamento \"" + current.label + "\".");
        }
        if (action.to == APROVADO && !precheckPassed) {
            throw ExcecaoApi.rule("A pré-verificação automática mais recente tem falhas. Registre pendência para o parceiro corrigir.");
        }
        return action.to;
    }
}
