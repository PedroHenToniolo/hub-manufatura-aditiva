package hub.demands;

import hub.auth.CurrentUser;
import hub.auth.Role;
import hub.common.ApiException;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static hub.demands.DemandAction.*;
import static hub.demands.DemandStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class DemandStateMachineTest {

    static final ObjectId PARTNER_ORG = new ObjectId();
    static final CurrentUser STAFF = new CurrentUser(new ObjectId(), "s@demo", "S", Set.of(Role.AACD_STAFF), null, false);
    static final CurrentUser TECH = new CurrentUser(new ObjectId(), "t@demo", "T", Set.of(Role.AACD_TECH), null, false);
    static final CurrentUser PARTNER = new CurrentUser(new ObjectId(), "p@demo", "P", Set.of(Role.PARTNER), PARTNER_ORG, false);
    static final CurrentUser OTHER_PARTNER = new CurrentUser(new ObjectId(), "o@demo", "O", Set.of(Role.PARTNER), new ObjectId(), false);

    @Test
    void happyPathFollowsTheDocumentedSequence() {
        assertEquals(ABERTA, DemandStateMachine.authorize(OPEN, RASCUNHO, STAFF, null));
        assertEquals(AGUARDANDO_ACEITE, DemandStateMachine.authorize(ASSIGN, ABERTA, STAFF, null));
        assertEquals(ATRIBUIDA, DemandStateMachine.authorize(ACCEPT, AGUARDANDO_ACEITE, PARTNER, PARTNER_ORG));
        assertEquals(EM_PRODUCAO, DemandStateMachine.authorize(START, ATRIBUIDA, PARTNER, PARTNER_ORG));
        assertEquals(AGUARDANDO_INSPECAO, DemandStateMachine.authorize(FINISH_PRODUCTION, EM_PRODUCAO, PARTNER, PARTNER_ORG));
        assertEquals(APROVADA, DemandStateMachine.authorize(APPROVE, AGUARDANDO_INSPECAO, TECH, PARTNER_ORG));
        assertEquals(ENTREGA_REGISTRADA, DemandStateMachine.authorize(REGISTER_DELIVERY, APROVADA, STAFF, PARTNER_ORG));
        assertEquals(CONCLUIDA, DemandStateMachine.authorize(COMPLETE, ENTREGA_REGISTRADA, STAFF, PARTNER_ORG));
    }

    @Test
    void refusalAndReturnGoBackToOpen() {
        assertEquals(ABERTA, DemandStateMachine.authorize(REFUSE, AGUARDANDO_ACEITE, PARTNER, PARTNER_ORG));
        assertEquals(ABERTA, DemandStateMachine.authorize(RETURN, ATRIBUIDA, PARTNER, PARTNER_ORG));
        assertEquals(ABERTA, DemandStateMachine.authorize(WITHDRAW, AGUARDANDO_ACEITE, STAFF, PARTNER_ORG));
    }

    @Test
    void reworkLoopsBackToProduction() {
        assertEquals(RETRABALHO, DemandStateMachine.authorize(REWORK, AGUARDANDO_INSPECAO, TECH, PARTNER_ORG));
        assertEquals(EM_PRODUCAO, DemandStateMachine.authorize(RESTART, RETRABALHO, PARTNER, PARTNER_ORG));
    }

    @Test
    void rejectionCanBeReopenedForRedistribution() {
        assertEquals(REPROVADA, DemandStateMachine.authorize(REJECT, AGUARDANDO_INSPECAO, TECH, PARTNER_ORG));
        assertEquals(ABERTA, DemandStateMachine.authorize(REOPEN, REPROVADA, STAFF, PARTNER_ORG));
    }

    @Test
    void cancelIsAllowedFromAnyNonFinalState() {
        for (DemandStatus s : DemandStatus.values()) {
            if (s.isFinal()) {
                assertThrows(ApiException.class, () -> DemandStateMachine.authorize(CANCEL, s, STAFF, null), s.name());
            } else {
                assertEquals(CANCELADA, DemandStateMachine.authorize(CANCEL, s, STAFF, null));
            }
        }
    }

    @Test
    void invalidTransitionIsConflict() {
        ApiException e = assertThrows(ApiException.class,
                () -> DemandStateMachine.authorize(COMPLETE, EM_PRODUCAO, STAFF, PARTNER_ORG));
        assertEquals(409, e.status());
    }

    @Test
    void skippingInspectionIsImpossible() {
        assertThrows(ApiException.class,
                () -> DemandStateMachine.authorize(REGISTER_DELIVERY, AGUARDANDO_INSPECAO, STAFF, PARTNER_ORG));
    }

    @Test
    void partnerOfAnotherOrganizationCannotAccept() {
        ApiException e = assertThrows(ApiException.class,
                () -> DemandStateMachine.authorize(ACCEPT, AGUARDANDO_ACEITE, OTHER_PARTNER, PARTNER_ORG));
        assertEquals(403, e.status());
    }

    @Test
    void staffCannotApproveInspection() {
        ApiException e = assertThrows(ApiException.class,
                () -> DemandStateMachine.authorize(APPROVE, AGUARDANDO_INSPECAO, STAFF, PARTNER_ORG));
        assertEquals(403, e.status());
    }

    @Test
    void partnerCannotAssignToItself() {
        assertThrows(ApiException.class, () -> DemandStateMachine.authorize(ASSIGN, ABERTA, PARTNER, PARTNER_ORG));
    }

    @Test
    void allowedActionsListOnlyWhatTheUserMayDoNow() {
        assertEquals(java.util.List.of(ACCEPT, REFUSE),
                DemandStateMachine.allowedActions(AGUARDANDO_ACEITE, PARTNER, PARTNER_ORG));
        assertEquals(java.util.List.of(WITHDRAW, CANCEL),
                DemandStateMachine.allowedActions(AGUARDANDO_ACEITE, STAFF, PARTNER_ORG));
        assertTrue(DemandStateMachine.allowedActions(AGUARDANDO_ACEITE, OTHER_PARTNER, PARTNER_ORG).isEmpty());
    }

    @Test
    void justificationRequirementIsDeclaredPerAction() {
        assertTrue(REFUSE.requiresJustification);
        assertTrue(CANCEL.requiresJustification);
        assertTrue(APPROVE.requiresJustification);
        assertFalse(ACCEPT.requiresJustification);
    }

    @Test
    void printerIsReleasedWhenWorkLeavesThePartner() {
        assertTrue(REFUSE.releasesPrinter);
        assertTrue(CANCEL.releasesPrinter);
        assertTrue(APPROVE.releasesPrinter);
        assertTrue(REJECT.releasesPrinter);
        assertFalse(REWORK.releasesPrinter);
    }
}
