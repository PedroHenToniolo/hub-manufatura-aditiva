package hub.orgs;

import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Updates;
import hub.admin.Settings;
import hub.audit.Audit;
import hub.auth.AuthService;
import hub.auth.CurrentUser;
import hub.auth.PasswordHasher;
import hub.auth.Role;
import hub.common.ApiException;
import hub.common.Body;
import hub.common.Db;
import hub.common.FieldCipher;
import hub.files.FileStore;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.ascending;

/** Autoatendimento do parceiro: cadastro, organização, disponibilidade, impressoras, equipe e documentos. */
public final class PartnerService {
    public static final List<String> PRINTER_STATUSES = List.of("DISPONIVEL", "MANUTENCAO", "INATIVA");
    static final int MAX_DOCUMENTS = 30;

    private final Db db;
    private final Settings settings;
    private final Audit audit;
    private final AuthService auth;
    private final FileStore files;
    private final FieldCipher cipher;

    public PartnerService(Db db, Settings settings, Audit audit, AuthService auth, FileStore files, FieldCipher cipher) {
        this.db = db;
        this.settings = settings;
        this.audit = audit;
        this.auth = auth;
        this.files = files;
        this.cipher = cipher;
    }

    // ---- Cadastro público -------------------------------------------------------------------

    public Document register(Body b) {
        Document org = organizationFields(b.child("organization"));
        Body contact = b.child("contact");
        String contactName = contact.text("name", 2, 120);
        String email = contact.email("email", true);
        String phone = contact.optText("phone", 30);
        String password = b.text("password", 1, 128);
        String violation = PasswordHasher.policyViolation(password);
        if (password != null && violation != null) b.reject("password", violation);
        Document availability = availabilityFields(b.child("availability"), true);
        List<Body> printerBodies = b.children("printers", 20);
        if (printerBodies.isEmpty()) b.reject("printers", "Cadastre ao menos uma impressora.");
        List<Document> printers = printerBodies.stream().map(this::printerFields).toList();
        if (!b.bool("consent", false)) b.reject("consent", "É necessário concordar com o uso dos dados para o credenciamento.");
        b.validate();

        if (db.users.find(eq("email", email)).first() != null) {
            throw ApiException.conflict("Já existe um cadastro com este e-mail. Use \"Esqueci minha senha\" para recuperar o acesso.");
        }
        ObjectId orgId = new ObjectId();
        Date now = new Date();
        org.append("_id", orgId).append("kind", "PARTNER")
                .append("contact", Contacts.seal(cipher, contactName, email, phone))
                .append("availability", availability.append("updatedAt", now))
                .append("accreditation", new Document("status", Accreditation.Status.EM_ANALISE.name())
                        .append("decisions", List.of()))
                .append("documents", List.of())
                .append("createdAt", now).append("updatedAt", now);
        db.organizations.insertOne(org);
        ObjectId userId = new ObjectId();
        try {
            db.users.insertOne(new Document("_id", userId).append("email", email).append("name", contactName)
                    .append("passwordHash", auth.hash(password)).append("roles", List.of(Role.PARTNER.name()))
                    .append("organizationId", orgId).append("orgManager", true).append("active", true)
                    .append("createdAt", now));
        } catch (MongoWriteException e) {
            db.organizations.deleteOne(eq("_id", orgId));
            throw ApiException.conflict("Já existe um cadastro com este e-mail.");
        }
        for (Document p : printers) {
            db.printers.insertOne(p.append("organizationId", orgId).append("createdAt", now).append("updatedAt", now));
        }
        Document precheck = refreshPrecheck(orgId);
        CurrentUser created = new CurrentUser(userId, email, contactName, java.util.Set.of(Role.PARTNER), orgId, true);
        audit.record(created, "PARTNER_REGISTERED", "organization", orgId, new Document("name", org.getString("name")));
        return new Document("organizationId", orgId).append("precheck", precheck);
    }

    // ---- Organização do parceiro ------------------------------------------------------------

    public Document myOrganization(CurrentUser user) {
        Document org = requireOwnOrg(user);
        org.append("printers", db.printers.find(eq("organizationId", org.getObjectId("_id"))).sort(ascending("name")).into(new ArrayList<>()));
        org.append("precheckDisclaimer", Precheck.DISCLAIMER);
        return Contacts.open(cipher, org);
    }

    public Document updateOrganization(CurrentUser user, Body b) {
        Document org = requireOwnOrg(user);
        Document fields = organizationFields(b);
        Body contact = b.child("contact");
        String contactName = contact.text("name", 2, 120);
        String email = contact.email("email", true);
        String phone = contact.optText("phone", 30);
        b.validate();
        Document contactDoc = Contacts.seal(cipher, contactName, email, phone);
        List<Bson> sets = new ArrayList<>();
        fields.forEach((k, v) -> sets.add(Updates.set(k, v)));
        sets.add(Updates.set("contact", contactDoc));
        sets.add(Updates.set("updatedAt", new Date()));
        db.organizations.updateOne(eq("_id", org.getObjectId("_id")), Updates.combine(sets));
        db.demands.updateMany(eq("assignedOrgId", org.getObjectId("_id")), Updates.set("assignedOrgName", fields.getString("name")));
        refreshPrecheck(org.getObjectId("_id"));
        audit.record(user, "ORGANIZATION_UPDATED", "organization", org.getObjectId("_id"), null);
        return myOrganization(user);
    }

    public Document updateAvailability(CurrentUser user, Body b) {
        Document org = requireOwnOrg(user);
        Document availability = availabilityFields(b, false);
        b.validate();
        db.organizations.updateOne(eq("_id", org.getObjectId("_id")), Updates.combine(
                Updates.set("availability", availability.append("updatedAt", new Date())),
                Updates.set("updatedAt", new Date())));
        refreshPrecheck(org.getObjectId("_id"));
        audit.record(user, "AVAILABILITY_UPDATED", "organization", org.getObjectId("_id"), availability);
        return myOrganization(user);
    }

    /** Parceiro com pendências reenvia para análise após corrigir. */
    public Document resubmit(CurrentUser user, Body b) {
        Document org = requireOwnOrg(user);
        String note = b.optText("note", 1000);
        b.validate();
        return NetworkService.applyAccreditation(db, audit, user, org, Accreditation.Action.SUBMIT, note,
                refreshPrecheck(org.getObjectId("_id")).getBoolean("passed"));
    }

    // ---- Impressoras --------------------------------------------------------------------------

    public List<Document> printers(CurrentUser user) {
        Document org = requireOwnOrg(user);
        return db.printers.find(eq("organizationId", org.getObjectId("_id"))).sort(ascending("name")).into(new ArrayList<>());
    }

    public Document addPrinter(CurrentUser user, Body b) {
        Document org = requireOwnOrg(user);
        Document p = printerFields(b);
        b.validate();
        Date now = new Date();
        p.append("organizationId", org.getObjectId("_id")).append("createdAt", now).append("updatedAt", now);
        db.printers.insertOne(p);
        refreshPrecheck(org.getObjectId("_id"));
        audit.record(user, "PRINTER_CREATED", "printer", p.getObjectId("_id"), new Document("name", p.getString("name")));
        return p;
    }

    public Document updatePrinter(CurrentUser user, ObjectId printerId, Body b) {
        Document existing = requireOwnPrinter(user, printerId);
        Document p = printerFields(b);
        b.validate();
        Object reservedFor = existing.get("reservedFor");
        boolean capabilityChange = !"DISPONIVEL".equals(p.getString("status"))
                || !Objects.equals(p.get("technology"), existing.get("technology"))
                || !Objects.equals(p.get("materials"), existing.get("materials"))
                || !Objects.equals(p.get("buildVolume"), existing.get("buildVolume"));
        if (reservedFor != null && capabilityChange) {
            throw ApiException.rule("Esta impressora está reservada para um trabalho em andamento: situação, tecnologia, materiais e volume ficam fixos até o trabalho ser concluído ou devolvido.");
        }
        p.remove("_id");
        p.remove("reservedFor");
        List<Bson> sets = new ArrayList<>();
        p.forEach((k, v) -> sets.add(Updates.set(k, v)));
        sets.add(Updates.set("updatedAt", new Date()));
        // Condicionado à reserva lida: uma atribuição concorrente não pode ser seguida de mudança de capacidade.
        long matched = db.printers.updateOne(and(eq("_id", printerId), eq("reservedFor", reservedFor)), Updates.combine(sets))
                .getMatchedCount();
        if (matched == 0) throw ApiException.conflict("A impressora acabou de ser reservada para um trabalho. Recarregue e tente novamente.");
        refreshPrecheck(existing.getObjectId("organizationId"));
        audit.record(user, "PRINTER_UPDATED", "printer", printerId, null);
        return db.printers.find(eq("_id", printerId)).first();
    }

    public void deletePrinter(CurrentUser user, ObjectId printerId) {
        Document existing = requireOwnPrinter(user, printerId);
        if (db.printers.deleteOne(and(eq("_id", printerId), eq("reservedFor", null))).getDeletedCount() == 0) {
            throw ApiException.rule("Impressora reservada para um trabalho em andamento não pode ser removida.");
        }
        refreshPrecheck(existing.getObjectId("organizationId"));
        audit.record(user, "PRINTER_DELETED", "printer", printerId, new Document("name", existing.getString("name")));
    }

    // ---- Equipe -------------------------------------------------------------------------------

    public List<Document> team(CurrentUser user) {
        Document org = requireOwnOrg(user);
        return db.users.find(eq("organizationId", org.getObjectId("_id")))
                .projection(new Document("name", 1).append("email", 1).append("orgManager", 1).append("active", 1)
                        .append("passwordHash", 1))
                .sort(ascending("name")).map(u -> {
                    boolean pending = u.get("passwordHash") == null;
                    u.remove("passwordHash");
                    return u.append("invitePending", pending);
                }).into(new ArrayList<>());
    }

    public Document addTeamMember(CurrentUser user, Body b) {
        Document org = requireOwnOrg(user);
        requireManager(user);
        PartnerGate.requireApproved(db, user);
        String name = b.text("name", 2, 120);
        String email = b.email("email", true);
        b.validate();
        ObjectId id = new ObjectId();
        try {
            db.users.insertOne(new Document("_id", id).append("email", email).append("name", name)
                    .append("passwordHash", null).append("roles", List.of(Role.PARTNER.name()))
                    .append("organizationId", org.getObjectId("_id")).append("orgManager", false)
                    .append("active", true).append("createdAt", new Date()));
        } catch (MongoWriteException e) {
            throw ApiException.conflict("Este e-mail já está cadastrado na plataforma.");
        }
        String link = auth.issueToken(id, "INVITE", AuthService.INVITE_TOKEN_TTL, user);
        audit.record(user, "TEAM_MEMBER_INVITED", "user", id, new Document("email", email));
        return new Document("user", new Document("_id", id).append("name", name).append("email", email))
                .append("inviteLink", link).append("expiresInHours", AuthService.INVITE_TOKEN_TTL.toHours());
    }

    public void deactivateTeamMember(CurrentUser user, ObjectId memberId) {
        requireOwnOrg(user);
        requireManager(user);
        if (memberId.equals(user.id())) throw ApiException.rule("Você não pode desativar o próprio acesso.");
        long changed = db.users.updateOne(and(eq("_id", memberId), eq("organizationId", user.organizationId())),
                Updates.set("active", false)).getModifiedCount();
        if (changed == 0) throw ApiException.notFound("Integrante");
        db.sessions.deleteMany(eq("userId", memberId));
        audit.record(user, "TEAM_MEMBER_DEACTIVATED", "user", memberId, null);
    }

    // ---- Documentos de credenciamento ---------------------------------------------------------

    public Document addDocument(CurrentUser user, FileStore.Incoming upload, String description) {
        Document org = requireOwnOrg(user);
        ObjectId orgId = org.getObjectId("_id");
        if (org.getList("documents", Document.class, List.of()).size() >= MAX_DOCUMENTS) {
            throw ApiException.rule("Limite de " + MAX_DOCUMENTS + " documentos por organização atingido. Fale com a AACD.");
        }
        Document ref = files.store(upload, List.of("pdf", "png", "jpg", "jpeg", "txt"),
                new Document("ownerType", "ORG").append("ownerId", orgId).append("uploadedBy", user.id()));
        ref.append("description", description).append("uploadedAt", new Date()).append("uploadedByName", user.name());
        db.organizations.updateOne(eq("_id", orgId), Updates.push("documents", ref));
        audit.record(user, "ORG_DOCUMENT_UPLOADED", "organization", orgId,
                new Document("file", ref.getString("name")).append("sha256", ref.getString("sha256")));
        return ref;
    }

    // ---- Pré-verificação ----------------------------------------------------------------------

    /** Recalcula e grava a pré-verificação automática da organização. */
    public Document refreshPrecheck(ObjectId orgId) {
        Document org = db.organizations.find(eq("_id", orgId)).first();
        if (org == null) throw ApiException.notFound("Organização");
        Document stored = toDocument(computePrecheck(db, settings, org));
        db.organizations.updateOne(eq("_id", orgId), Updates.set("accreditation.precheck", stored));
        return stored;
    }

    static Precheck.Result computePrecheck(Db db, Settings settings, Document org) {
        Document contact = org.get("contact", new Document());
        Document availability = org.get("availability", new Document());
        Precheck.OrgInfo info = new Precheck.OrgInfo(org.getString("name"), org.getString("partnerType"),
                contact.getString("name"), contact.getString("email"), org.getString("city"), org.getString("state"),
                availability.getInteger("weeklyHours"), availability.getInteger("leadTimeDays"));
        List<Precheck.PrinterInfo> printers = db.printers.find(eq("organizationId", org.getObjectId("_id")))
                .map(p -> new Precheck.PrinterInfo(p.getString("name"), p.getString("technology"),
                        p.getList("materials", String.class, List.of()), Settings.toVolume(p.get("buildVolume")),
                        p.getString("status")))
                .into(new ArrayList<>());
        return Precheck.run(info, printers, settings.precheckRequirements());
    }

    static Document toDocument(Precheck.Result r) {
        List<Document> items = r.items().stream().map(i -> new Document("rule", i.rule())
                .append("level", i.level().name()).append("message", i.message())).toList();
        return new Document("passed", r.passed()).append("items", items).append("at", new Date())
                .append("disclaimer", Precheck.DISCLAIMER);
    }

    // ---- Validação de campos ------------------------------------------------------------------

    private Document organizationFields(Body o) {
        String name = o.text("name", 3, 160);
        String type = o.text("partnerType", 1, 20);
        if (type != null && !Settings.PARTNER_TYPES.contains(type)) o.reject("partnerType", "Tipo de parceiro inválido.");
        String city = o.text("city", 2, 80);
        String state = o.text("state", 2, 2);
        Double lat = o.optDouble("lat", -90, 90);
        Double lng = o.optDouble("lng", -180, 180);
        if ((lat == null) != (lng == null)) o.reject("lat", "Informe latitude e longitude juntas, ou deixe ambas vazias.");
        Document location = null;
        if (lat != null && lng != null) {
            location = new Document("lat", lat).append("lng", lng).append("source", "INFORMADA");
        } else if (city != null && Settings.MUNICIPALITIES.containsKey(city)) {
            double[] c = Settings.MUNICIPALITIES.get(city);
            location = new Document("lat", c[0]).append("lng", c[1]).append("source", "CENTRO_DO_MUNICIPIO");
        }
        return new Document("name", name).append("partnerType", type).append("description", o.optText("description", 1000))
                .append("city", city).append("state", state == null ? null : state.toUpperCase()).append("location", location);
    }

    private Document availabilityFields(Body a, boolean registering) {
        Integer hours = a.integer("weeklyHours", 0, 168);
        Integer lead = a.integer("leadTimeDays", 1, 365);
        boolean accepting = registering || a.bool("accepting", true);
        return new Document("accepting", accepting).append("weeklyHours", hours).append("leadTimeDays", lead)
                .append("notes", a.optText("notes", 500));
    }

    private Document printerFields(Body p) {
        String technology = p.text("technology", 2, 30);
        if (technology != null && !settings.technologies().contains(technology)) {
            p.reject("technology", "Tecnologia fora do catálogo: " + String.join(", ", settings.technologies()) + ".");
        }
        List<String> materials = p.textList("materials", 20, 40);
        List<String> catalog = settings.materials();
        if (materials.isEmpty()) p.reject("materials", "Informe ao menos um material suportado.");
        if (!catalog.containsAll(materials)) p.reject("materials", "Materiais fora do catálogo: use " + String.join(", ", catalog) + ".");
        String status = p.optText("status", 20);
        if (status == null) status = "DISPONIVEL";
        if (!PRINTER_STATUSES.contains(status)) p.reject("status", "Situação inválida.");
        Document volume = Settings.volume(p.child("buildVolume"), true);
        return new Document("_id", new ObjectId()).append("name", p.text("name", 2, 80))
                .append("model", p.optText("model", 120)).append("technology", technology)
                .append("buildVolume", volume).append("materials", materials)
                .append("nozzleMm", p.optDouble("nozzleMm", 0.1, 3.0))
                .append("status", status).append("notes", p.optText("notes", 500)).append("reservedFor", null);
    }

    // ---- Acesso -------------------------------------------------------------------------------

    private Document requireOwnOrg(CurrentUser user) {
        if (!user.has(Role.PARTNER) || user.organizationId() == null) throw ApiException.forbidden();
        Document org = db.organizations.find(and(eq("_id", user.organizationId()), eq("kind", "PARTNER"))).first();
        if (org == null) throw ApiException.forbidden();
        return org;
    }

    private Document requireOwnPrinter(CurrentUser user, ObjectId printerId) {
        requireOwnOrg(user);
        Document p = db.printers.find(and(eq("_id", printerId), eq("organizationId", user.organizationId()))).first();
        if (p == null) throw ApiException.notFound("Impressora");
        return p;
    }

    private static void requireManager(CurrentUser user) {
        if (!user.orgManager()) {
            throw new ApiException(403, "FORBIDDEN", "Somente o gestor da organização pode gerenciar a equipe.");
        }
    }
}
