package hub.autenticacao;

import org.bson.types.ObjectId;

import java.util.Set;

public record UsuarioAtual(ObjectId id, String email, String name, Set<Perfil> roles,
                          ObjectId organizationId, boolean orgManager) {

    public boolean has(Perfil role) { return roles.contains(role); }

    public boolean isPartnerOf(ObjectId orgId) {
        return has(Perfil.PARTNER) && organizationId != null && organizationId.equals(orgId);
    }
}
