package hub.parceiros;

import hub.autenticacao.Perfil;
import hub.autenticacao.UsuarioAtual;
import hub.comum.ExcecaoApi;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static hub.parceiros.Credenciamento.Action.*;
import static hub.parceiros.Credenciamento.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class CredenciamentoTeste {

    static final ObjectId ORG = new ObjectId();
    static final UsuarioAtual STAFF = new UsuarioAtual(new ObjectId(), "s", "S", Set.of(Perfil.AACD_STAFF), null, false);
    static final UsuarioAtual TECH = new UsuarioAtual(new ObjectId(), "t", "T", Set.of(Perfil.AACD_TECH), null, false);
    static final UsuarioAtual PARTNER = new UsuarioAtual(new ObjectId(), "p", "P", Set.of(Perfil.PARTNER), ORG, true);
    static final UsuarioAtual ADMIN = new UsuarioAtual(new ObjectId(), "a", "A", Set.of(Perfil.ADMIN), null, false);

    @Test
    void pendencyCorrectionAndApproval() {
        assertEquals(PENDENCIAS, Credenciamento.authorize(PENDENCY, EM_ANALISE, STAFF, ORG, true));
        assertEquals(EM_ANALISE, Credenciamento.authorize(SUBMIT, PENDENCIAS, PARTNER, ORG, true));
        assertEquals(APROVADO, Credenciamento.authorize(APPROVE, EM_ANALISE, TECH, ORG, true));
    }

    @Test
    void suspensionAndReactivation() {
        assertEquals(SUSPENSO, Credenciamento.authorize(SUSPEND, APROVADO, TECH, ORG, true));
        assertEquals(APROVADO, Credenciamento.authorize(REACTIVATE, SUSPENSO, TECH, ORG, true));
    }

    @Test
    void approvalIsBlockedWhenAutomaticPrecheckFailed() {
        ExcecaoApi e = assertThrows(ExcecaoApi.class,
                () -> Credenciamento.authorize(APPROVE, EM_ANALISE, TECH, ORG, false));
        assertEquals(422, e.status());
    }

    @Test
    void staffCannotApproveButAdminAndTechCan() {
        assertEquals(403, assertThrows(ExcecaoApi.class,
                () -> Credenciamento.authorize(APPROVE, EM_ANALISE, STAFF, ORG, true)).status());
        assertEquals(APROVADO, Credenciamento.authorize(APPROVE, EM_ANALISE, ADMIN, ORG, true));
        assertEquals(REJEITADO, Credenciamento.authorize(REJECT, EM_ANALISE, ADMIN, ORG, true));
    }

    @Test
    void adminApprovalIsAlsoBlockedByFailedPrecheck() {
        assertEquals(422, assertThrows(ExcecaoApi.class,
                () -> Credenciamento.authorize(APPROVE, EM_ANALISE, ADMIN, ORG, false)).status());
    }

    @Test
    void onlyApprovedOrSuspendedOrganizationsWorkOnJobs() {
        assertTrue(Credenciamento.canWorkOnJobs(APROVADO));
        assertTrue(Credenciamento.canWorkOnJobs(SUSPENSO), "suspensa conclui o que já recebeu, mas não recebe novos");
        assertFalse(Credenciamento.canWorkOnJobs(EM_ANALISE));
        assertFalse(Credenciamento.canWorkOnJobs(PENDENCIAS));
        assertFalse(Credenciamento.canWorkOnJobs(REJEITADO));
    }

    @Test
    void restrictionMessageTellsThePartnerWhatToDo() {
        assertTrue(Credenciamento.restrictionMessage(EM_ANALISE).contains("aguarda a aprovação"));
        assertTrue(Credenciamento.restrictionMessage(PENDENCIAS).contains("reenvie"));
        assertTrue(Credenciamento.restrictionMessage(REJEITADO).contains("não foi aprovado"));
        assertTrue(Credenciamento.restrictionMessage(SUSPENSO).contains("suspenso"));
    }

    @Test
    void partnerCannotApproveItself() {
        assertEquals(403, assertThrows(ExcecaoApi.class,
                () -> Credenciamento.authorize(APPROVE, EM_ANALISE, PARTNER, ORG, true)).status());
    }

    @Test
    void partnerOfAnotherOrgCannotResubmit() {
        UsuarioAtual other = new UsuarioAtual(new ObjectId(), "o", "O", Set.of(Perfil.PARTNER), new ObjectId(), true);
        assertEquals(403, assertThrows(ExcecaoApi.class,
                () -> Credenciamento.authorize(SUBMIT, PENDENCIAS, other, ORG, true)).status());
    }

    @Test
    void rejectedCannotBeApprovedDirectly() {
        assertEquals(409, assertThrows(ExcecaoApi.class,
                () -> Credenciamento.authorize(APPROVE, REJEITADO, TECH, ORG, true)).status());
    }
}
