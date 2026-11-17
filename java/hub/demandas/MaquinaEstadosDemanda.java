package hub.demandas;

import hub.autenticacao.Perfil;
import hub.autenticacao.UsuarioAtual;
import hub.comum.ExcecaoApi;
import org.bson.types.ObjectId;

import java.util.Arrays;
import java.util.List;

public final class MaquinaEstadosDemanda {
    private MaquinaEstadosDemanda() {}

    /**
     * Valida quem pode executar a ação e se ela parte do estado atual.
     * Devolve o estado de destino; lança 403 (ator) ou 409 (estado).
     */
    public static StatusDemanda authorize(AcaoDemanda action, StatusDemanda current,
                                         UsuarioAtual user, ObjectId assignedOrgId) {
        if (!isActor(action, user, assignedOrgId)) throw ExcecaoApi.forbidden();
        if (!action.from.contains(current)) {
            throw ExcecaoApi.conflict("Ação \"" + action.label + "\" não é permitida na situação \""
                    + current.label + "\".");
        }
        return action.to;
    }

    public static List<AcaoDemanda> allowedActions(StatusDemanda current, UsuarioAtual user, ObjectId assignedOrgId) {
        return Arrays.stream(AcaoDemanda.values())
                .filter(a -> a.from.contains(current) && isActor(a, user, assignedOrgId))
                .toList();
    }

    private static boolean isActor(AcaoDemanda action, UsuarioAtual user, ObjectId assignedOrgId) {
        return switch (action.actor) {
            case STAFF -> user.has(Perfil.AACD_STAFF);
            case TECH -> user.has(Perfil.AACD_TECH);
            case ASSIGNED_PARTNER -> assignedOrgId != null && user.isPartnerOf(assignedOrgId);
        };
    }
}
