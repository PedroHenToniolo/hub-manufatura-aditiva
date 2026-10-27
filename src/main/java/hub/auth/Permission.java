package hub.auth;

import hub.common.ApiException;

import java.util.EnumSet;
import java.util.Set;

import static hub.auth.Role.*;

/**
 * Matriz de permissões por perfil (docs/SPEC.md §2). Ações do parceiro dependem da
 * organização do recurso e são verificadas com {@link CurrentUser#isPartnerOf}.
 */
public enum Permission {
    USERS_MANAGE(ADMIN),
    ORGS_MANAGE(ADMIN),
    SETTINGS_MANAGE(ADMIN),
    AUDIT_VIEW(ADMIN),
    REPORTS_VIEW(ADMIN, AACD_STAFF, AACD_TECH),
    DASHBOARD_AACD(AACD_STAFF, AACD_TECH),
    DEMAND_VIEW(AACD_STAFF, AACD_TECH),
    DEMAND_EDIT(AACD_STAFF),
    DEMAND_ASSIGN(AACD_STAFF),
    DEMAND_OCCURRENCE(AACD_STAFF, AACD_TECH),
    FILE_HOMOLOGATE(AACD_TECH),
    MATCHING_VIEW(AACD_STAFF, AACD_TECH),
    INSPECTION_RECORD(AACD_TECH),
    PROTOCOL_VIEW(AACD_STAFF, AACD_TECH),
    PROTOCOL_MANAGE(AACD_TECH),
    NETWORK_VIEW(ADMIN, AACD_STAFF, AACD_TECH),
    ACCREDITATION_PENDENCY(ADMIN, AACD_STAFF, AACD_TECH),
    ACCREDITATION_DECIDE(ADMIN, AACD_TECH);

    private final Set<Role> roles;

    Permission(Role first, Role... rest) {
        this.roles = EnumSet.of(first, rest);
    }

    public boolean allows(CurrentUser user) {
        return user != null && user.roles().stream().anyMatch(roles::contains);
    }

    public void require(CurrentUser user) {
        if (!allows(user)) throw ApiException.forbidden();
    }
}
