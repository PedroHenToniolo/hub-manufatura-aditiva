package hub.auth;

import hub.common.ApiException;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PermissionTest {

    static CurrentUser user(Role... roles) {
        return new CurrentUser(new ObjectId(), "x@demo.hub", "X", Set.of(roles), new ObjectId(), false);
    }

    @Test
    void adminManagesUsersButDoesNotSeeDemands() {
        CurrentUser admin = user(Role.ADMIN);
        assertTrue(Permission.USERS_MANAGE.allows(admin));
        assertTrue(Permission.AUDIT_VIEW.allows(admin));
        assertFalse(Permission.DEMAND_VIEW.allows(admin));
        assertFalse(Permission.MATCHING_VIEW.allows(admin));
        assertFalse(Permission.INSPECTION_RECORD.allows(admin));
    }

    @Test
    void adminReviewsAndDecidesPartnerAccreditation() {
        CurrentUser admin = user(Role.ADMIN);
        assertTrue(Permission.NETWORK_VIEW.allows(admin));
        assertTrue(Permission.ACCREDITATION_PENDENCY.allows(admin));
        assertTrue(Permission.ACCREDITATION_DECIDE.allows(admin));
    }

    @Test
    void staffDistributesWorkButCannotInspectOrDecideAccreditation() {
        CurrentUser staff = user(Role.AACD_STAFF);
        assertTrue(Permission.DEMAND_EDIT.allows(staff));
        assertTrue(Permission.DEMAND_ASSIGN.allows(staff));
        assertFalse(Permission.INSPECTION_RECORD.allows(staff));
        assertFalse(Permission.ACCREDITATION_DECIDE.allows(staff));
        assertTrue(Permission.ACCREDITATION_PENDENCY.allows(staff));
    }

    @Test
    void techManagesProtocolsAndInspectionsButDoesNotAssign() {
        CurrentUser tech = user(Role.AACD_TECH);
        assertTrue(Permission.PROTOCOL_MANAGE.allows(tech));
        assertTrue(Permission.INSPECTION_RECORD.allows(tech));
        assertTrue(Permission.FILE_HOMOLOGATE.allows(tech));
        assertFalse(Permission.DEMAND_ASSIGN.allows(tech));
    }

    @Test
    void partnerHasNoAacdOrAdminPermission() {
        CurrentUser partner = user(Role.PARTNER);
        for (Permission p : Permission.values()) {
            assertFalse(p.allows(partner), p.name());
        }
    }

    @Test
    void accumulatedRolesCombinePermissions() {
        CurrentUser both = user(Role.AACD_STAFF, Role.AACD_TECH);
        assertTrue(Permission.DEMAND_ASSIGN.allows(both));
        assertTrue(Permission.INSPECTION_RECORD.allows(both));
    }

    @Test
    void requireThrowsForbidden() {
        ApiException e = assertThrows(ApiException.class,
                () -> Permission.USERS_MANAGE.require(user(Role.AACD_STAFF)));
        assertEquals(403, e.status());
    }
}
