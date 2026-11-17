package hub.demandas;

import hub.autenticacao.Perfil;
import hub.autenticacao.UsuarioAtual;
import hub.comum.ExcecaoApi;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static hub.demandas.AcaoDemanda.*;
import static hub.demandas.StatusDemanda.*;
import static org.junit.jupiter.api.Assertions.*;

class MaquinaEstadosDemandaTeste {

    static final ObjectId PARTNER_ORG = new ObjectId();
    static final UsuarioAtual STAFF = new UsuarioAtual(new ObjectId(), "s@demo", "S", Set.of(Perfil.AACD_STAFF), null, false);
    static final UsuarioAtual TECH = new UsuarioAtual(new ObjectId(), "t@demo", "T", Set.of(Perfil.AACD_TECH), null, false);
    static final UsuarioAtual PARTNER = new UsuarioAtual(new ObjectId(), "p@demo", "P", Set.of(Perfil.PARTNER), PARTNER_ORG, false);
    static final UsuarioAtual OTHER_PARTNER = new UsuarioAtual(new ObjectId(), "o@demo", "O", Set.of(Perfil.PARTNER), new ObjectId(), false);

    @Test
    void happyPathFollowsTheDocumentedSequence() {
        assertEquals(ABERTA, MaquinaEstadosDemanda.authorize(OPEN, RASCUNHO, STAFF, null));
        assertEquals(AGUARDANDO_ACEITE, MaquinaEstadosDemanda.authorize(ASSIGN, ABERTA, STAFF, null));
        assertEquals(ATRIBUIDA, MaquinaEstadosDemanda.authorize(ACCEPT, AGUARDANDO_ACEITE, PARTNER, PARTNER_ORG));
        assertEquals(EM_PRODUCAO, MaquinaEstadosDemanda.authorize(START, ATRIBUIDA, PARTNER, PARTNER_ORG));
        assertEquals(AGUARDANDO_INSPECAO, MaquinaEstadosDemanda.authorize(FINISH_PRODUCTION, EM_PRODUCAO, PARTNER, PARTNER_ORG));
        assertEquals(APROVADA, MaquinaEstadosDemanda.authorize(APPROVE, AGUARDANDO_INSPECAO, TECH, PARTNER_ORG));
        assertEquals(ENTREGA_REGISTRADA, MaquinaEstadosDemanda.authorize(REGISTER_DELIVERY, APROVADA, STAFF, PARTNER_ORG));
        assertEquals(CONCLUIDA, MaquinaEstadosDemanda.authorize(COMPLETE, ENTREGA_REGISTRADA, STAFF, PARTNER_ORG));
    }

    @Test
    void refusalAndReturnGoBackToOpen() {
        assertEquals(ABERTA, MaquinaEstadosDemanda.authorize(REFUSE, AGUARDANDO_ACEITE, PARTNER, PARTNER_ORG));
        assertEquals(ABERTA, MaquinaEstadosDemanda.authorize(RETURN, ATRIBUIDA, PARTNER, PARTNER_ORG));
        assertEquals(ABERTA, MaquinaEstadosDemanda.authorize(WITHDRAW, AGUARDANDO_ACEITE, STAFF, PARTNER_ORG));
    }

    @Test
    void reworkLoopsBackToProduction() {
        assertEquals(RETRABALHO, MaquinaEstadosDemanda.authorize(REWORK, AGUARDANDO_INSPECAO, TECH, PARTNER_ORG));
        assertEquals(EM_PRODUCAO, MaquinaEstadosDemanda.authorize(RESTART, RETRABALHO, PARTNER, PARTNER_ORG));
    }

    @Test
    void rejectionCanBeReopenedForRedistribution() {
        assertEquals(REPROVADA, MaquinaEstadosDemanda.authorize(REJECT, AGUARDANDO_INSPECAO, TECH, PARTNER_ORG));
        assertEquals(ABERTA, MaquinaEstadosDemanda.authorize(REOPEN, REPROVADA, STAFF, PARTNER_ORG));
    }

    @Test
    void cancelIsAllowedFromAnyNonFinalState() {
        for (StatusDemanda s : StatusDemanda.values()) {
            if (s.isFinal()) {
                assertThrows(ExcecaoApi.class, () -> MaquinaEstadosDemanda.authorize(CANCEL, s, STAFF, null), s.name());
            } else {
                assertEquals(CANCELADA, MaquinaEstadosDemanda.authorize(CANCEL, s, STAFF, null));
            }
        }
    }

    @Test
    void invalidTransitionIsConflict() {
        ExcecaoApi e = assertThrows(ExcecaoApi.class,
                () -> MaquinaEstadosDemanda.authorize(COMPLETE, EM_PRODUCAO, STAFF, PARTNER_ORG));
        assertEquals(409, e.status());
    }

    @Test
    void skippingInspectionIsImpossible() {
        assertThrows(ExcecaoApi.class,
                () -> MaquinaEstadosDemanda.authorize(REGISTER_DELIVERY, AGUARDANDO_INSPECAO, STAFF, PARTNER_ORG));
    }

    @Test
    void partnerOfAnotherOrganizationCannotAccept() {
        ExcecaoApi e = assertThrows(ExcecaoApi.class,
                () -> MaquinaEstadosDemanda.authorize(ACCEPT, AGUARDANDO_ACEITE, OTHER_PARTNER, PARTNER_ORG));
        assertEquals(403, e.status());
    }

    @Test
    void staffCannotApproveInspection() {
        ExcecaoApi e = assertThrows(ExcecaoApi.class,
                () -> MaquinaEstadosDemanda.authorize(APPROVE, AGUARDANDO_INSPECAO, STAFF, PARTNER_ORG));
        assertEquals(403, e.status());
    }

    @Test
    void partnerCannotAssignToItself() {
        assertThrows(ExcecaoApi.class, () -> MaquinaEstadosDemanda.authorize(ASSIGN, ABERTA, PARTNER, PARTNER_ORG));
    }

    @Test
    void allowedActionsListOnlyWhatTheUserMayDoNow() {
        assertEquals(java.util.List.of(ACCEPT, REFUSE),
                MaquinaEstadosDemanda.allowedActions(AGUARDANDO_ACEITE, PARTNER, PARTNER_ORG));
        assertEquals(java.util.List.of(WITHDRAW, CANCEL),
                MaquinaEstadosDemanda.allowedActions(AGUARDANDO_ACEITE, STAFF, PARTNER_ORG));
        assertTrue(MaquinaEstadosDemanda.allowedActions(AGUARDANDO_ACEITE, OTHER_PARTNER, PARTNER_ORG).isEmpty());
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
