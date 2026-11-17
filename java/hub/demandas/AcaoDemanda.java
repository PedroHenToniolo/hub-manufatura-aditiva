package hub.demandas;

import java.util.EnumSet;
import java.util.Set;

import static hub.demandas.StatusDemanda.*;

/** Transições da máquina de estados (documentacao/ESPECIFICACAO.md §3.3). */
public enum AcaoDemanda {
    OPEN("Abrir demanda", Actor.STAFF, false, false, ABERTA, RASCUNHO),
    ASSIGN("Atribuir a parceiro", Actor.STAFF, false, false, AGUARDANDO_ACEITE, ABERTA),
    WITHDRAW("Retirar atribuição", Actor.STAFF, true, true, ABERTA, AGUARDANDO_ACEITE),
    ACCEPT("Aceitar trabalho", Actor.ASSIGNED_PARTNER, false, false, ATRIBUIDA, AGUARDANDO_ACEITE),
    REFUSE("Recusar trabalho", Actor.ASSIGNED_PARTNER, true, true, ABERTA, AGUARDANDO_ACEITE),
    RETURN("Devolver trabalho", Actor.ASSIGNED_PARTNER, true, true, ABERTA, ATRIBUIDA),
    START("Iniciar produção", Actor.ASSIGNED_PARTNER, false, false, EM_PRODUCAO, ATRIBUIDA),
    FINISH_PRODUCTION("Concluir fabricação", Actor.ASSIGNED_PARTNER, false, false, AGUARDANDO_INSPECAO, EM_PRODUCAO),
    APPROVE("Aprovar na inspeção", Actor.TECH, true, true, APROVADA, AGUARDANDO_INSPECAO),
    REWORK("Solicitar retrabalho", Actor.TECH, true, false, RETRABALHO, AGUARDANDO_INSPECAO),
    REJECT("Reprovar", Actor.TECH, true, true, REPROVADA, AGUARDANDO_INSPECAO),
    RESTART("Reiniciar produção (retrabalho)", Actor.ASSIGNED_PARTNER, false, false, EM_PRODUCAO, RETRABALHO),
    REOPEN("Reabrir para redistribuição", Actor.STAFF, true, false, ABERTA, REPROVADA),
    REGISTER_DELIVERY("Registrar entrega", Actor.STAFF, false, false, ENTREGA_REGISTRADA, APROVADA),
    COMPLETE("Concluir", Actor.STAFF, false, false, CONCLUIDA, ENTREGA_REGISTRADA),
    CANCEL("Cancelar demanda", Actor.STAFF, true, true, CANCELADA,
            RASCUNHO, ABERTA, AGUARDANDO_ACEITE, ATRIBUIDA, EM_PRODUCAO, AGUARDANDO_INSPECAO,
            RETRABALHO, REPROVADA, APROVADA, ENTREGA_REGISTRADA);

    public enum Actor { STAFF, TECH, ASSIGNED_PARTNER }

    public final String label;
    public final Actor actor;
    public final boolean requiresJustification;
    public final boolean releasesPrinter;
    public final StatusDemanda to;
    public final Set<StatusDemanda> from;

    AcaoDemanda(String label, Actor actor, boolean requiresJustification, boolean releasesPrinter,
                 StatusDemanda to, StatusDemanda first, StatusDemanda... rest) {
        this.label = label;
        this.actor = actor;
        this.requiresJustification = requiresJustification;
        this.releasesPrinter = releasesPrinter;
        this.to = to;
        this.from = EnumSet.of(first, rest);
    }
}
