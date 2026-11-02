package hub.admin;

import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Updates;
import hub.audit.Audit;
import hub.auth.AuthService;
import hub.auth.CurrentUser;
import hub.auth.Permission;
import hub.auth.Role;
import hub.common.ApiException;
import hub.common.Body;
import hub.common.Db;
import hub.common.Json;
import hub.common.Page;
import hub.orgs.Accreditation;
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
public final class AdminService {
    private static final Document USER_PROJECTION = new Document("passwordHash", 0);

    private final Db db;
    private final Audit audit;
    private final AuthService auth;

    public AdminService(Db db, Audit audit, AuthService auth) {
        this.db = db;
        this.audit = audit;
        this.auth = auth;
    }

    public Document users(CurrentUser admin, String q, Role role, Page page) {
        Permission.USERS_MANAGE.require(admin);
        List<Bson> f = new ArrayList<>();
        if (q != null) {
            Pattern p = Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE);
            f.add(or(regex("name", p), regex("email", p)));
        }
        if (role != null) f.add(eq("roles", role.name()));
        return page.query(db.users, f.isEmpty() ? new Document() : and(f), ascending("name"), USER_PROJECTION, Json::api);
    }

    public Document createUser(CurrentUser admin, Body b) {
        Permission.USERS_MANAGE.require(admin);
        Document fields = userFields(b);
        String email = b.email("email", true);
        b.validate();
        ObjectId id = new ObjectId();
        try {
            db.users.insertOne(fields.append("_id", id).append("email", email).append("passwordHash", null)
                    .append("createdAt", new Date()));
        } catch (MongoWriteException e) {
            throw ApiException.conflict("Já existe um usuário com este e-mail.");
        }
        String link = auth.issueToken(id, "INVITE", AuthService.INVITE_TOKEN_TTL, admin);
        audit.record(admin, "USER_CREATED", "user", id, new Document("email", email).append("roles", fields.get("roles")));
        return new Document("user", db.users.find(eq("_id", id)).projection(USER_PROJECTION).first())
                .append("inviteLink", link).append("expiresInHours", AuthService.INVITE_TOKEN_TTL.toHours());
    }

    public Document updateUser(CurrentUser admin, ObjectId id, Body b) {
        Permission.USERS_MANAGE.require(admin);
        Document existing = db.users.find(eq("_id", id)).first();
        if (existing == null) throw ApiException.notFound("Usuário");
        Document fields = userFields(b);
        b.validate();
        if (id.equals(admin.id()) && (!fields.getBoolean("active") || !fields.getList("roles", String.class).contains(Role.ADMIN.name()))) {
            throw ApiException.rule("Você não pode remover o próprio acesso de administrador nem se desativar.");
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

    public Document resetLink(CurrentUser admin, ObjectId id) {
        Permission.USERS_MANAGE.require(admin);
        Document user = db.users.find(eq("_id", id)).first();
        if (user == null) throw ApiException.notFound("Usuário");
        String link = auth.issueToken(id, "RESET", AuthService.RESET_TOKEN_TTL, admin);
        audit.record(admin, "USER_RESET_LINK_ISSUED", "user", id, null);
        return new Document("link", link).append("expiresInMinutes", AuthService.RESET_TOKEN_TTL.toMinutes());
    }

    public Document organizations(CurrentUser admin, String q, String kind, Page page) {
        Permission.ORGS_MANAGE.require(admin);
        List<Bson> f = new ArrayList<>();
        if (q != null) f.add(regex("name", Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE)));
        if (kind != null) f.add(eq("kind", kind));
        Document projection = new Document("name", 1).append("kind", 1).append("partnerType", 1).append("city", 1)
                .append("state", 1).append("accreditation.status", 1).append("demo", 1).append("createdAt", 1);
        return page.query(db.organizations, f.isEmpty() ? new Document() : and(f), ascending("name"), projection, Json::api);
    }

    /** Cria unidade AACD ou instituição parceira cadastrada pelo administrador (entra em análise). */
    public Document createOrganization(CurrentUser admin, Body b) {
        Permission.ORGS_MANAGE.require(admin);
        String kind = b.text("kind", 4, 10);
        if (kind != null && !List.of("AACD", "PARTNER").contains(kind)) b.reject("kind", "Tipo inválido.");
        String name = b.text("name", 3, 160);
        String partnerType = b.optText("partnerType", 20);
        if ("PARTNER".equals(kind) && (partnerType == null || !Settings.PARTNER_TYPES.contains(partnerType))) {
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
            double[] c = Settings.MUNICIPALITIES.get(city);
            org.append("location", c == null ? null : new Document("lat", c[0]).append("lng", c[1]).append("source", "CENTRO_DO_MUNICIPIO"))
                    .append("contact", new Document()).append("documents", List.of())
                    .append("availability", new Document("accepting", false))
                    .append("accreditation", new Document("status", Accreditation.Status.EM_ANALISE.name()).append("decisions", List.of()));
        }
        db.organizations.insertOne(org);
        audit.record(admin, "ORGANIZATION_CREATED", "organization", org.getObjectId("_id"), new Document("name", name).append("kind", kind));
        return org;
    }

    public Document updateOrganization(CurrentUser admin, ObjectId id, Body b) {
        Permission.ORGS_MANAGE.require(admin);
        String name = b.text("name", 3, 160);
        String city = b.text("city", 2, 80);
        String state = b.text("state", 2, 2);
        b.validate();
        long changed = db.organizations.updateOne(eq("_id", id), Updates.combine(Updates.set("name", name),
                Updates.set("city", city), Updates.set("state", state.toUpperCase()), Updates.set("updatedAt", new Date())))
                .getMatchedCount();
        if (changed == 0) throw ApiException.notFound("Instituição");
        db.demands.updateMany(eq("assignedOrgId", id), Updates.set("assignedOrgName", name));
        audit.record(admin, "ORGANIZATION_UPDATED", "organization", id, new Document("name", name));
        // O contato criptografado só é aberto nas telas que o exibem (rede e organização do parceiro).
        return db.organizations.find(eq("_id", id)).projection(new Document("contact", 0)).first();
    }

    private Document userFields(Body b) {
        String name = b.text("name", 2, 120);
        List<String> rawRoles = b.textList("roles", 4, 20);
        Set<Role> roles = EnumSet.noneOf(Role.class);
        for (String r : rawRoles) {
            try {
                roles.add(Role.valueOf(r));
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
                if (roles.contains(Role.PARTNER) && !"PARTNER".equals(org.getString("kind"))) {
                    b.reject("organizationId", "Parceiro produtor deve pertencer a uma instituição parceira.");
                }
            }
        }
        if (roles.contains(Role.PARTNER) && orgId == null) b.reject("organizationId", "Parceiro produtor precisa de uma instituição parceira.");
        if (roles.contains(Role.PARTNER) && roles.size() > 1) {
            b.reject("roles", "O perfil de parceiro não pode ser combinado com perfis da AACD ou de administração.");
        }
        return new Document("name", name).append("roles", roles.stream().map(Enum::name).sorted().toList())
                .append("organizationId", orgId).append("orgManager", roles.contains(Role.PARTNER) && b.bool("orgManager", false))
                .append("active", b.bool("active", true));
    }
}
