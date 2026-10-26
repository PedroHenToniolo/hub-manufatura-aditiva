package hub.auth;

import org.bson.types.ObjectId;

import java.util.Arrays;
import java.util.Set;

public record CurrentUser(ObjectId id, String email, String name, Set<Role> roles,
                          ObjectId organizationId, boolean orgManager) {

    public boolean has(Role role) { return roles.contains(role); }

    public boolean hasAny(Role... any) { return Arrays.stream(any).anyMatch(roles::contains); }

    public boolean isPartnerOf(ObjectId orgId) {
        return has(Role.PARTNER) && organizationId != null && organizationId.equals(orgId);
    }
}
