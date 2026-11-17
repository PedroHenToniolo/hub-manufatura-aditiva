package hub.parceiros;

import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Updates;
import hub.administracao.Parametros;
import hub.arquivos.ArmazenamentoArquivos;
import hub.auditoria.Auditoria;
import hub.autenticacao.GeradorHashSenha;
import hub.autenticacao.Perfil;
import hub.autenticacao.ServicoAutenticacao;
import hub.autenticacao.UsuarioAtual;
import hub.banco.BancoDados;
import hub.comum.CifraCampo;
import hub.comum.CorpoRequisicao;
import hub.comum.ExcecaoApi;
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
public final class ServicoParceiros {
    public static final List<String> PRINTER_STATUSES = List.of("DISPONIVEL", "MANUTENCAO", "INATIVA");
    static final int MAX_DOCUMENTS = 30;

    private final BancoDados db;
    private final Parametros settings;
    private final Auditoria audit;
    private final ServicoAutenticacao auth;
    private final ArmazenamentoArquivos files;
    private final CifraCampo cipher;

    public ServicoParceiros(BancoDados db, Parametros settings, Auditoria audit, ServicoAutenticacao auth, ArmazenamentoArquivos files, CifraCampo cipher) {
        this.db = db;
        this.settings = settings;
        this.audit = audit;
        this.auth = auth;
        this.files = files;
        this.cipher = cipher;
    }

    // ---- Cadastro público -------------------------------------------------------------------

    public Document register(CorpoRequisicao b) {
        Document org = organizationFields(b.child("organization"));
        CorpoRequisicao contact = b.child("contact");
        String contactName = contact.text("name", 2, 120);
        String email = contact.email("email", true);
        String phone = contact.optText("phone", 30);
        String password = b.text("password", 1, 128);
        String violation = GeradorHashSenha.policyViolation(password);
        if (password != null && violation != null) b.reject("password", violation);
        Document availability = availabilityFields(b.child("availability"), true);
        List<CorpoRequisicao> printerBodies = b.children("printers", 20);
        if (printerBodies.isEmpty()) b.reject("printers", "Cadastre ao menos uma impressora.");
        List<Document> printers = printerBodies.stream().map(this::printerFields).toList();
        if (!b.bool("consent", false)) b.reject("consent", "É necessário concordar com o uso dos dados para o credenciamento.");
        b.validate();

        if (db.users.find(eq("email", email)).first() != null) {
            throw ExcecaoApi.conflict("Já existe um cadastro com este e-mail. Use \"Esqueci minha senha\" para recuperar o acesso.");
        }
        ObjectId orgId = new ObjectId();
        Date now = new Date();
        org.append("_id", orgId).append("kind", "PARTNER")
                .append("contact", Contatos.seal(cipher, contactName, email, phone))
                .append("availability", availability.append("updatedAt", now))
                .append("accreditation", new Document("status", Credenciamento.Status.EM_ANALISE.name())
                        .append("decisions", List.of()))
                .append("documents", List.of())
                .append("createdAt", now).append("updatedAt", now);
        db.organizations.insertOne(org);
        ObjectId userId = new ObjectId();
        try {
            db.users.insertOne(new Document("_id", userId).append("email", email).append("name", contactName)
                    .append("passwordHash", auth.hash(password)).append("roles", List.of(Perfil.PARTNER.name()))
                    .append("organizationId", orgId).append("orgManager", true).append("active", true)
                    .append("createdAt", now));
        } catch (MongoWriteException e) {
            db.organizations.deleteOne(eq("_id", orgId));
            throw ExcecaoApi.conflict("Já existe um cadastro com este e-mail.");
        }
        for (Document p : printers) {
            db.printers.insertOne(p.append("organizationId", orgId).append("createdAt", now).append("updatedAt", now));
        }
        Document precheck = refreshPrecheck(orgId);
        UsuarioAtual created = new UsuarioAtual(userId, email, contactName, java.util.Set.of(Perfil.PARTNER), orgId, true);
        audit.record(created, "PARTNER_REGISTERED", "organization", orgId, new Document("name", org.getString("name")));
        return new Document("organizationId", orgId).append("precheck", precheck);
    }

    // ---- Organização do parceiro ------------------------------------------------------------

    public Document myOrganization(UsuarioAtual user) {
        Document org = requireOwnOrg(user);
        org.append("printers", db.printers.find(eq("organizationId", org.getObjectId("_id"))).sort(ascending("name")).into(new ArrayList<>()));
        org.append("precheckDisclaimer", PreVerificacao.DISCLAIMER);
        return Contatos.open(cipher, org);
    }

    public Document updateOrganization(UsuarioAtual user, CorpoRequisicao b) {
        Document org = requireOwnOrg(user);
        Document fields = organizationFields(b);
        CorpoRequisicao contact = b.child("contact");
        String contactName = contact.text("name", 2, 120);
        String email = contact.email("email", true);
        String phone = contact.optText("phone", 30);
        b.validate();
        Document contactDoc = Contatos.seal(cipher, contactName, email, phone);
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

    public Document updateAvailability(UsuarioAtual user, CorpoRequisicao b) {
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
    public Document resubmit(UsuarioAtual user, CorpoRequisicao b) {
        Document org = requireOwnOrg(user);
        String note = b.optText("note", 1000);
        b.validate();
        return ServicoRede.applyAccreditation(db, audit, user, org, Credenciamento.Action.SUBMIT, note,
                refreshPrecheck(org.getObjectId("_id")).getBoolean("passed"));
    }

    // ---- Impressoras --------------------------------------------------------------------------

    public List<Document> printers(UsuarioAtual user) {
        Document org = requireOwnOrg(user);
        return db.printers.find(eq("organizationId", org.getObjectId("_id"))).sort(ascending("name")).into(new ArrayList<>());
    }

    public Document addPrinter(UsuarioAtual user, CorpoRequisicao b) {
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

    public Document updatePrinter(UsuarioAtual user, ObjectId printerId, CorpoRequisicao b) {
        Document existing = requireOwnPrinter(user, printerId);
        Document p = printerFields(b);
        b.validate();
        Object reservedFor = existing.get("reservedFor");
        boolean capabilityChange = !"DISPONIVEL".equals(p.getString("status"))
                || !Objects.equals(p.get("technology"), existing.get("technology"))
                || !Objects.equals(p.get("materials"), existing.get("materials"))
                || !Objects.equals(p.get("buildVolume"), existing.get("buildVolume"));
        if (reservedFor != null && capabilityChange) {
            throw ExcecaoApi.rule("Esta impressora está reservada para um trabalho em andamento: situação, tecnologia, materiais e volume ficam fixos até o trabalho ser concluído ou devolvido.");
        }
        p.remove("_id");
        p.remove("reservedFor");
        List<Bson> sets = new ArrayList<>();
        p.forEach((k, v) -> sets.add(Updates.set(k, v)));
        sets.add(Updates.set("updatedAt", new Date()));
        // Condicionado à reserva lida: uma atribuição concorrente não pode ser seguida de mudança de capacidade.
        long matched = db.printers.updateOne(and(eq("_id", printerId), eq("reservedFor", reservedFor)), Updates.combine(sets))
                .getMatchedCount();
        if (matched == 0) throw ExcecaoApi.conflict("A impressora acabou de ser reservada para um trabalho. Recarregue e tente novamente.");
        refreshPrecheck(existing.getObjectId("organizationId"));
        audit.record(user, "PRINTER_UPDATED", "printer", printerId, null);
        return db.printers.find(eq("_id", printerId)).first();
    }

    public void deletePrinter(UsuarioAtual user, ObjectId printerId) {
        Document existing = requireOwnPrinter(user, printerId);
        if (db.printers.deleteOne(and(eq("_id", printerId), eq("reservedFor", null))).getDeletedCount() == 0) {
            throw ExcecaoApi.rule("Impressora reservada para um trabalho em andamento não pode ser removida.");
        }
        refreshPrecheck(existing.getObjectId("organizationId"));
        audit.record(user, "PRINTER_DELETED", "printer", printerId, new Document("name", existing.getString("name")));
    }

    // ---- Equipe -------------------------------------------------------------------------------

    public List<Document> team(UsuarioAtual user) {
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

    public Document addTeamMember(UsuarioAtual user, CorpoRequisicao b) {
        Document org = requireOwnOrg(user);
        requireManager(user);
        BloqueioParceiro.requireApproved(db, user);
        String name = b.text("name", 2, 120);
        String email = b.email("email", true);
        b.validate();
        ObjectId id = new ObjectId();
        try {
            db.users.insertOne(new Document("_id", id).append("email", email).append("name", name)
                    .append("passwordHash", null).append("roles", List.of(Perfil.PARTNER.name()))
                    .append("organizationId", org.getObjectId("_id")).append("orgManager", false)
                    .append("active", true).append("createdAt", new Date()));
        } catch (MongoWriteException e) {
            throw ExcecaoApi.conflict("Este e-mail já está cadastrado na plataforma.");
        }
        String link = auth.issueToken(id, "INVITE", ServicoAutenticacao.INVITE_TOKEN_TTL, user);
        audit.record(user, "TEAM_MEMBER_INVITED", "user", id, new Document("email", email));
        return new Document("user", new Document("_id", id).append("name", name).append("email", email))
                .append("inviteLink", link).append("expiresInHours", ServicoAutenticacao.INVITE_TOKEN_TTL.toHours());
    }

    public void deactivateTeamMember(UsuarioAtual user, ObjectId memberId) {
        requireOwnOrg(user);
        requireManager(user);
        if (memberId.equals(user.id())) throw ExcecaoApi.rule("Você não pode desativar o próprio acesso.");
        long changed = db.users.updateOne(and(eq("_id", memberId), eq("organizationId", user.organizationId())),
                Updates.set("active", false)).getModifiedCount();
        if (changed == 0) throw ExcecaoApi.notFound("Integrante");
        db.sessions.deleteMany(eq("userId", memberId));
        audit.record(user, "TEAM_MEMBER_DEACTIVATED", "user", memberId, null);
    }

    // ---- Documentos de credenciamento ---------------------------------------------------------

    public Document addDocument(UsuarioAtual user, ArmazenamentoArquivos.Incoming upload, String description) {
        Document org = requireOwnOrg(user);
        ObjectId orgId = org.getObjectId("_id");
        if (org.getList("documents", Document.class, List.of()).size() >= MAX_DOCUMENTS) {
            throw ExcecaoApi.rule("Limite de " + MAX_DOCUMENTS + " documentos por organização atingido. Fale com a AACD.");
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
        if (org == null) throw ExcecaoApi.notFound("Organização");
        Document stored = toDocument(computePrecheck(db, settings, org));
        db.organizations.updateOne(eq("_id", orgId), Updates.set("accreditation.precheck", stored));
        return stored;
    }

    static PreVerificacao.Result computePrecheck(BancoDados db, Parametros settings, Document org) {
        Document contact = org.get("contact", new Document());
        Document availability = org.get("availability", new Document());
        PreVerificacao.OrgInfo info = new PreVerificacao.OrgInfo(org.getString("name"), org.getString("partnerType"),
                contact.getString("name"), contact.getString("email"), org.getString("city"), org.getString("state"),
                availability.getInteger("weeklyHours"), availability.getInteger("leadTimeDays"));
        List<PreVerificacao.PrinterInfo> printers = db.printers.find(eq("organizationId", org.getObjectId("_id")))
                .map(p -> new PreVerificacao.PrinterInfo(p.getString("name"), p.getString("technology"),
                        p.getList("materials", String.class, List.of()), Parametros.toVolume(p.get("buildVolume")),
                        p.getString("status")))
                .into(new ArrayList<>());
        return PreVerificacao.run(info, printers, settings.precheckRequirements());
    }

    static Document toDocument(PreVerificacao.Result r) {
        List<Document> items = r.items().stream().map(i -> new Document("rule", i.rule())
                .append("level", i.level().name()).append("message", i.message())).toList();
        return new Document("passed", r.passed()).append("items", items).append("at", new Date())
                .append("disclaimer", PreVerificacao.DISCLAIMER);
    }

    // ---- Validação de campos ------------------------------------------------------------------

    private Document organizationFields(CorpoRequisicao o) {
        String name = o.text("name", 3, 160);
        String type = o.text("partnerType", 1, 20);
        if (type != null && !Parametros.PARTNER_TYPES.contains(type)) o.reject("partnerType", "Tipo de parceiro inválido.");
        String city = o.text("city", 2, 80);
        String state = o.text("state", 2, 2);
        Double lat = o.optDouble("lat", -90, 90);
        Double lng = o.optDouble("lng", -180, 180);
        if ((lat == null) != (lng == null)) o.reject("lat", "Informe latitude e longitude juntas, ou deixe ambas vazias.");
        Document location = null;
        if (lat != null && lng != null) {
            location = new Document("lat", lat).append("lng", lng).append("source", "INFORMADA");
        } else if (city != null && Parametros.MUNICIPALITIES.containsKey(city)) {
            double[] c = Parametros.MUNICIPALITIES.get(city);
            location = new Document("lat", c[0]).append("lng", c[1]).append("source", "CENTRO_DO_MUNICIPIO");
        }
        return new Document("name", name).append("partnerType", type).append("description", o.optText("description", 1000))
                .append("city", city).append("state", state == null ? null : state.toUpperCase()).append("location", location);
    }

    private Document availabilityFields(CorpoRequisicao a, boolean registering) {
        Integer hours = a.integer("weeklyHours", 0, 168);
        Integer lead = a.integer("leadTimeDays", 1, 365);
        boolean accepting = registering || a.bool("accepting", true);
        return new Document("accepting", accepting).append("weeklyHours", hours).append("leadTimeDays", lead)
                .append("notes", a.optText("notes", 500));
    }

    private Document printerFields(CorpoRequisicao p) {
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
        Document volume = Parametros.volume(p.child("buildVolume"), true);
        return new Document("_id", new ObjectId()).append("name", p.text("name", 2, 80))
                .append("model", p.optText("model", 120)).append("technology", technology)
                .append("buildVolume", volume).append("materials", materials)
                .append("nozzleMm", p.optDouble("nozzleMm", 0.1, 3.0))
                .append("status", status).append("notes", p.optText("notes", 500)).append("reservedFor", null);
    }

    // ---- Acesso -------------------------------------------------------------------------------

    private Document requireOwnOrg(UsuarioAtual user) {
        if (!user.has(Perfil.PARTNER) || user.organizationId() == null) throw ExcecaoApi.forbidden();
        Document org = db.organizations.find(and(eq("_id", user.organizationId()), eq("kind", "PARTNER"))).first();
        if (org == null) throw ExcecaoApi.forbidden();
        return org;
    }

    private Document requireOwnPrinter(UsuarioAtual user, ObjectId printerId) {
        requireOwnOrg(user);
        Document p = db.printers.find(and(eq("_id", printerId), eq("organizationId", user.organizationId()))).first();
        if (p == null) throw ExcecaoApi.notFound("Impressora");
        return p;
    }

    private static void requireManager(UsuarioAtual user) {
        if (!user.orgManager()) {
            throw new ExcecaoApi(403, "FORBIDDEN", "Somente o gestor da organização pode gerenciar a equipe.");
        }
    }
}
