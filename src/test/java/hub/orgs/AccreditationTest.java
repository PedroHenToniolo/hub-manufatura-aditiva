package hub.orgs;

import hub.auth.CurrentUser;
import hub.auth.Role;
import hub.common.ApiException;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static hub.orgs.Accreditation.Action.*;
import static hub.orgs.Accreditation.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class AccreditationTest {

    static final ObjectId ORG = new ObjectId();
    static final CurrentUser STAFF = new CurrentUser(new ObjectId(), "s", "S", Set.of(Role.AACD_STAFF), null, false);
    static final CurrentUser TECH = new CurrentUser(new ObjectId(), "t", "T", Set.of(Role.AACD_TECH), null, false);
    static final CurrentUser PARTNER = new CurrentUser(new ObjectId(), "p", "P", Set.of(Role.PARTNER), ORG, true);
    static final CurrentUser ADMIN = new CurrentUser(new ObjectId(), "a", "A", Set.of(Role.ADMIN), null, false);

    @Test
    void pendencyCorrectionAndApproval() {
        assertEquals(PENDENCIAS, Accreditation.authorize(PENDENCY, EM_ANALISE, STAFF, ORG, true));
        assertEquals(EM_ANALISE, Accreditation.authorize(SUBMIT, PENDENCIAS, PARTNER, ORG, true));
        assertEquals(APROVADO, Accreditation.authorize(APPROVE, EM_ANALISE, TECH, ORG, true));
    }

    @Test
    void suspensionAndReactivation() {
        assertEquals(SUSPENSO, Accreditation.authorize(SUSPEND, APROVADO, TECH, ORG, true));
        assertEquals(APROVADO, Accreditation.authorize(REACTIVATE, SUSPENSO, TECH, ORG, true));
    }

    @Test
    void approvalIsBlockedWhenAutomaticPrecheckFailed() {
        ApiException e = assertThrows(ApiException.class,
                () -> Accreditation.authorize(APPROVE, EM_ANALISE, TECH, ORG, false));
        assertEquals(422, e.status());
    }

    @Test
    void staffCannotApproveButAdminAndTechCan() {
        assertEquals(403, assertThrows(ApiException.class,
                () -> Accreditation.authorize(APPROVE, EM_ANALISE, STAFF, ORG, true)).status());
        assertEquals(APROVADO, Accreditation.authorize(APPROVE, EM_ANALISE, ADMIN, ORG, true));
        assertEquals(REJEITADO, Accreditation.authorize(REJECT, EM_ANALISE, ADMIN, ORG, true));
    }

    @Test
    void adminApprovalIsAlsoBlockedByFailedPrecheck() {
        assertEquals(422, assertThrows(ApiException.class,
                () -> Accreditation.authorize(APPROVE, EM_ANALISE, ADMIN, ORG, false)).status());
    }

    @Test
    void onlyApprovedOrSuspendedOrganizationsWorkOnJobs() {
        assertTrue(Accreditation.canWorkOnJobs(APROVADO));
        assertTrue(Accreditation.canWorkOnJobs(SUSPENSO), "suspensa conclui o que já recebeu, mas não recebe novos");
        assertFalse(Accreditation.canWorkOnJobs(EM_ANALISE));
        assertFalse(Accreditation.canWorkOnJobs(PENDENCIAS));
        assertFalse(Accreditation.canWorkOnJobs(REJEITADO));
    }

    @Test
    void restrictionMessageTellsThePartnerWhatToDo() {
        assertTrue(Accreditation.restrictionMessage(EM_ANALISE).contains("aguarda a aprovação"));
        assertTrue(Accreditation.restrictionMessage(PENDENCIAS).contains("reenvie"));
        assertTrue(Accreditation.restrictionMessage(REJEITADO).contains("não foi aprovado"));
        assertTrue(Accreditation.restrictionMessage(SUSPENSO).contains("suspenso"));
    }

    @Test
    void partnerCannotApproveItself() {
        assertEquals(403, assertThrows(ApiException.class,
                () -> Accreditation.authorize(APPROVE, EM_ANALISE, PARTNER, ORG, true)).status());
    }

    @Test
    void partnerOfAnotherOrgCannotResubmit() {
        CurrentUser other = new CurrentUser(new ObjectId(), "o", "O", Set.of(Role.PARTNER), new ObjectId(), true);
        assertEquals(403, assertThrows(ApiException.class,
                () -> Accreditation.authorize(SUBMIT, PENDENCIAS, other, ORG, true)).status());
    }

    @Test
    void rejectedCannotBeApprovedDirectly() {
        assertEquals(409, assertThrows(ApiException.class,
                () -> Accreditation.authorize(APPROVE, REJEITADO, TECH, ORG, true)).status());
    }
}
