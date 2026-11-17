package hub.administracao;

import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Updates;
import hub.auditoria.Auditoria;
import hub.autenticacao.Perfil;
import hub.autenticacao.Permissao;
import hub.autenticacao.ServicoAutenticacao;
import hub.autenticacao.UsuarioAtual;
import hub.banco.BancoDados;
import hub.comum.CorpoRequisicao;
import hub.comum.ExcecaoApi;
import hub.comum.Json;
import hub.comum.Pagina;
import hub.parceiros.Credenciamento;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.ascending;

/** Usuários, perfis e instituições (somente administrador). */
public final class ServicoAdministracao {
    private static final Document USER_PROJECTION = new Document("passwordHash", 0);

    private final BancoDados db;
    private final Auditoria audit;
    private final ServicoAutenticacao auth;

    public ServicoAdministracao(BancoDados db, Auditoria audit, ServicoAutenticacao auth) {
        this.db = db;
        this.audit = audit;
        this.auth = auth;
    }

    public Document users(UsuarioAtual admin, String q, Perfil role, Pagina page) {
        Permissao.USERS_MANAGE.require(admin);
        List<Bson> f = new ArrayList<>();
        if (q != null) {
            Pattern p = Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE);
            f.add(or(regex("name", p), regex("email", p)));
        }
        if (role != null) f.add(eq("roles", role.name()));
        return page.query(db.users, f.isEmpty() ? new Document() : and(f), ascending("name"), USER_PROJECTION, Json::api);
    }

    public Document createUser(UsuarioAtual admin, CorpoRequisicao b) {
        Permissao.USERS_MANAGE.require(admin);
        Document fields = userFields(b);
        String email = b.email("email", true);
        b.validate();
        ObjectId id = new ObjectId();
        try {
            db.users.insertOne(fields.append("_id", id).append("email", email).append("passwordHash", null)
                    .append("createdAt", new Date()));
        } catch (MongoWriteException e) {
            throw ExcecaoApi.conflict("Já existe um usuário com este e-mail.");
        }
        String link = auth.issueToken(id, "INVITE", ServicoAutenticacao.INVITE_TOKEN_TTL, admin);
        audit.record(admin, "USER_CREATED", "user", id, new Document("email", email).append("roles", fields.get("roles")));
        return new Document("user", db.users.find(eq("_id", id)).projection(USER_PROJECTION).first())
                .append("inviteLink", link).append("expiresInHours", ServicoAutenticacao.INVITE_TOKEN_TTL.toHours());
    }

    public Document updateUser(UsuarioAtual admin, ObjectId id, CorpoRequisicao b) {
        Permissao.USERS_MANAGE.require(admin);
        Document existing = db.users.find(eq("_id", id)).first();
        if (existing == null) throw ExcecaoApi.notFound("Usuário");
        Document fields = userFields(b);
        b.validate();
        if (id.equals(admin.id()) && (!fields.getBoolean("active") || !fields.getList("roles", String.class).contains(Perfil.ADMIN.name()))) {
            throw ExcecaoApi.rule("Você não pode remover o próprio acesso de administrador nem se desativar.");
        }
        List<Bson> sets = new ArrayList<>();
        fields.forEach((k, v) -> sets.add(Updates.set(k, v)));
        db.users.updateOne(eq("_id", id), Updates.combine(sets));
        if (!fields.getBoolean("active") || !fields.get("roles").equals(existing.get("roles"))) {
            db.sessions.deleteMany(eq("userId", id));
        }
        audit.record(admin, "USER_UPDATED", "user", id, new Document("rolesBefore", existing.get("roles"))
                .append("rolesAfter", fields.get("roles")).append("active", fields.get("active")));
        return db.users.find(eq("_id", id)).projection(USER_PROJECTION).first();
    }

    public Document resetLink(UsuarioAtual admin, ObjectId id) {
        Permissao.USERS_MANAGE.require(admin);
        Document user = db.users.find(eq("_id", id)).first();
        if (user == null) throw ExcecaoApi.notFound("Usuário");
        String link = auth.issueToken(id, "RESET", ServicoAutenticacao.RESET_TOKEN_TTL, admin);
        audit.record(admin, "USER_RESET_LINK_ISSUED", "user", id, null);
        return new Document("link", link).append("expiresInMinutes", ServicoAutenticacao.RESET_TOKEN_TTL.toMinutes());
    }

    public Document organizations(UsuarioAtual admin, String q, String kind, Pagina page) {
        Permissao.ORGS_MANAGE.require(admin);
        List<Bson> f = new ArrayList<>();
        if (q != null) f.add(regex("name", Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE)));
        if (kind != null) f.add(eq("kind", kind));
        Document projection = new Document("name", 1).append("kind", 1).append("partnerType", 1).append("city", 1)
                .append("state", 1).append("accreditation.status", 1).append("demo", 1).append("createdAt", 1);
        return page.query(db.organizations, f.isEmpty() ? new Document() : and(f), ascending("name"), projection, Json::api);
    }

    /** Cria unidade AACD ou instituição parceira cadastrada pelo administrador (entra em análise). */
    public Document createOrganization(UsuarioAtual admin, CorpoRequisicao b) {
        Permissao.ORGS_MANAGE.require(admin);
        String kind = b.text("kind", 4, 10);
        if (kind != null && !List.of("AACD", "PARTNER").contains(kind)) b.reject("kind", "Tipo inválido.");
        String name = b.text("name", 3, 160);
        String partnerType = b.optText("partnerType", 20);
        if ("PARTNER".equals(kind) && (partnerType == null || !Parametros.PARTNER_TYPES.contains(partnerType))) {
            b.reject("partnerType", "Informe o tipo de parceiro.");
        }
        String city = b.text("city", 2, 80);
        String state = b.text("state", 2, 2);
        b.validate();
        Date now = new Date();
        Document org = new Document("_id", new ObjectId()).append("kind", kind).append("name", name)
                .append("partnerType", "PARTNER".equals(kind) ? partnerType : null).append("city", city)
                .append("state", state.toUpperCase()).append("createdAt", now).append("updatedAt", now);
        if ("PARTNER".equals(kind)) {
            double[] c = Parametros.MUNICIPALITIES.get(city);
            org.append("location", c == null ? null : new Document("lat", c[0]).append("lng", c[1]).append("source", "CENTRO_DO_MUNICIPIO"))
                    .append("contact", new Document()).append("documents", List.of())
                    .append("availability", new Document("accepting", false))
                    .append("accreditation", new Document("status", Credenciamento.Status.EM_ANALISE.name()).append("decisions", List.of()));
        }
        db.organizations.insertOne(org);
        audit.record(admin, "ORGANIZATION_CREATED", "organization", org.getObjectId("_id"), new Document("name", name).append("kind", kind));
        return org;
    }

    public Document updateOrganization(UsuarioAtual admin, ObjectId id, CorpoRequisicao b) {
        Permissao.ORGS_MANAGE.require(admin);
        String name = b.text("name", 3, 160);
        String city = b.text("city", 2, 80);
        String state = b.text("state", 2, 2);
        b.validate();
        long changed = db.organizations.updateOne(eq("_id", id), Updates.combine(Updates.set("name", name),
                Updates.set("city", city), Updates.set("state", state.toUpperCase()), Updates.set("updatedAt", new Date())))
                .getMatchedCount();
        if (changed == 0) throw ExcecaoApi.notFound("Instituição");
        db.demands.updateMany(eq("assignedOrgId", id), Updates.set("assignedOrgName", name));
        audit.record(admin, "ORGANIZATION_UPDATED", "organization", id, new Document("name", name));
        // O contato criptografado só é aberto nas telas que o exibem (rede e organização do parceiro).
        return db.organizations.find(eq("_id", id)).projection(new Document("contact", 0)).first();
    }

    private Document userFields(CorpoRequisicao b) {
        String name = b.text("name", 2, 120);
        List<String> rawRoles = b.textList("roles", 4, 20);
        Set<Perfil> roles = EnumSet.noneOf(Perfil.class);
        for (String r : rawRoles) {
            try {
                roles.add(Perfil.valueOf(r));
            } catch (IllegalArgumentException e) {
                b.reject("roles", "Perfil inválido: " + r);
            }
        }
        if (roles.isEmpty()) b.reject("roles", "Selecione ao menos um perfil.");
        String orgRaw = b.optText("organizationId", 24);
        ObjectId orgId = null;
        if (orgRaw != null) {
            Document org = ObjectId.isValid(orgRaw) ? db.organizations.find(eq("_id", new ObjectId(orgRaw))).first() : null;
            if (org == null) b.reject("organizationId", "Instituição não encontrada.");
            else {
                orgId = org.getObjectId("_id");
                if (roles.contains(Perfil.PARTNER) && !"PARTNER".equals(org.getString("kind"))) {
                    b.reject("organizationId", "Parceiro produtor deve pertencer a uma instituição parceira.");
                }
            }
        }
        if (roles.contains(Perfil.PARTNER) && orgId == null) b.reject("organizationId", "Parceiro produtor precisa de uma instituição parceira.");
        if (roles.contains(Perfil.PARTNER) && roles.size() > 1) {
            b.reject("roles", "O perfil de parceiro não pode ser combinado com perfis da AACD ou de administração.");
        }
        return new Document("name", name).append("roles", roles.stream().map(Enum::name).sorted().toList())
                .append("organizationId", orgId).append("orgManager", roles.contains(Perfil.PARTNER) && b.bool("orgManager", false))
                .append("active", b.bool("active", true));
    }
}
