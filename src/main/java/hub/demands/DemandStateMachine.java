package hub.demands;

import hub.auth.CurrentUser;
import hub.auth.Role;
import hub.common.ApiException;
import org.bson.types.ObjectId;

import java.util.Arrays;
import java.util.List;

public final class DemandStateMachine {
    private DemandStateMachine() {}

    /**
     * Valida quem pode executar a ação e se ela parte do estado atual.
     * Devolve o estado de destino; lança 403 (ator) ou 409 (estado).
     */
    public static DemandStatus authorize(DemandAction action, DemandStatus current,
                                         CurrentUser user, ObjectId assignedOrgId) {
        if (!isActor(action, user, assignedOrgId)) throw ApiException.forbidden();
        if (!action.from.contains(current)) {
            throw ApiException.conflict("Ação \"" + action.label + "\" não é permitida na situação \""
                    + current.label + "\".");
        }
        return action.to;
    }

    public static List<DemandAction> allowedActions(DemandStatus current, CurrentUser user, ObjectId assignedOrgId) {
        return Arrays.stream(DemandAction.values())
                .filter(a -> a.from.contains(current) && isActor(a, user, assignedOrgId))
                .toList();
    }

    private static boolean isActor(DemandAction action, CurrentUser user, ObjectId assignedOrgId) {
        return switch (action.actor) {
            case STAFF -> user.has(Role.AACD_STAFF);
            case TECH -> user.has(Role.AACD_TECH);
            case ASSIGNED_PARTNER -> assignedOrgId != null && user.isPartnerOf(assignedOrgId);
        };
    }
}
