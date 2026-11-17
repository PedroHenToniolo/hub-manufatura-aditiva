package hub.autenticacao;

import hub.comum.ExcecaoApi;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PermissaoTeste {

    static UsuarioAtual user(Perfil... roles) {
        return new UsuarioAtual(new ObjectId(), "x@demo.hub", "X", Set.of(roles), new ObjectId(), false);
    }

    @Test
    void adminManagesUsersButDoesNotSeeDemands() {
        UsuarioAtual admin = user(Perfil.ADMIN);
        assertTrue(Permissao.USERS_MANAGE.allows(admin));
        assertTrue(Permissao.AUDIT_VIEW.allows(admin));
        assertFalse(Permissao.DEMAND_VIEW.allows(admin));
        assertFalse(Permissao.MATCHING_VIEW.allows(admin));
        assertFalse(Permissao.INSPECTION_RECORD.allows(admin));
    }

    @Test
    void adminReviewsAndDecidesPartnerAccreditation() {
        UsuarioAtual admin = user(Perfil.ADMIN);
        assertTrue(Permissao.NETWORK_VIEW.allows(admin));
        assertTrue(Permissao.ACCREDITATION_PENDENCY.allows(admin));
        assertTrue(Permissao.ACCREDITATION_DECIDE.allows(admin));
    }

    @Test
    void staffDistributesWorkButCannotInspectOrDecideAccreditation() {
        UsuarioAtual staff = user(Perfil.AACD_STAFF);
        assertTrue(Permissao.DEMAND_EDIT.allows(staff));
        assertTrue(Permissao.DEMAND_ASSIGN.allows(staff));
        assertFalse(Permissao.INSPECTION_RECORD.allows(staff));
        assertFalse(Permissao.ACCREDITATION_DECIDE.allows(staff));
        assertTrue(Permissao.ACCREDITATION_PENDENCY.allows(staff));
    }

    @Test
    void techManagesProtocolsAndInspectionsButDoesNotAssign() {
        UsuarioAtual tech = user(Perfil.AACD_TECH);
        assertTrue(Permissao.PROTOCOL_MANAGE.allows(tech));
        assertTrue(Permissao.INSPECTION_RECORD.allows(tech));
        assertTrue(Permissao.FILE_HOMOLOGATE.allows(tech));
        assertFalse(Permissao.DEMAND_ASSIGN.allows(tech));
    }

    @Test
    void partnerHasNoAacdOrAdminPermission() {
        UsuarioAtual partner = user(Perfil.PARTNER);
        for (Permissao p : Permissao.values()) {
            assertFalse(p.allows(partner), p.name());
        }
    }

    @Test
    void accumulatedRolesCombinePermissions() {
        UsuarioAtual both = user(Perfil.AACD_STAFF, Perfil.AACD_TECH);
        assertTrue(Permissao.DEMAND_ASSIGN.allows(both));
        assertTrue(Permissao.INSPECTION_RECORD.allows(both));
    }

    @Test
    void requireThrowsForbidden() {
        ExcecaoApi e = assertThrows(ExcecaoApi.class,
                () -> Permissao.USERS_MANAGE.require(user(Perfil.AACD_STAFF)));
        assertEquals(403, e.status());
    }
}
