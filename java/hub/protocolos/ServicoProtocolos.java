package hub.protocolos;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import hub.administracao.Parametros;
import hub.arquivos.ArmazenamentoArquivos;
import hub.auditoria.Auditoria;
import hub.autenticacao.Permissao;
import hub.autenticacao.UsuarioAtual;
import hub.banco.BancoDados;
import hub.comum.CorpoRequisicao;
import hub.comum.ExcecaoApi;
import hub.comum.Json;
import hub.comum.Pagina;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.ascending;

/**
 * Protocolos técnicos versionados. Versão homologada é imutável; mudança = nova versão.
 * Demandas guardam cópia da versão usada (ADR-007), então nada muda silenciosamente.
 */
public final class ServicoProtocolos {
    private static final Pattern CODE = Pattern.compile("^[A-Z0-9][A-Z0-9-]{2,29}$");

    private final BancoDados db;
    private final Parametros settings;
    private final Auditoria audit;
    private final ArmazenamentoArquivos files;

    public ServicoProtocolos(BancoDados db, Parametros settings, Auditoria audit, ArmazenamentoArquivos files) {
        this.db = db;
        this.settings = settings;
        this.audit = audit;
        this.files = files;
    }

    public Document list(UsuarioAtual user, String q, Pagina page) {
        Permissao.PROTOCOL_VIEW.require(user);
        Bson filter = q == null ? new Document()
                : or(regex("code", Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE)),
                regex("title", Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE)));
        Bson projection = new Document("code", 1).append("title", 1).append("currentVersion", 1)
                .append("versions.number", 1).append("versions.status", 1).append("updatedAt", 1).append("demo", 1);
        return page.query(db.protocols, filter, ascending("code"), projection, Json::api);
    }

    public Document get(UsuarioAtual user, ObjectId id) {
        Permissao.PROTOCOL_VIEW.require(user);
        return require(id);
    }

    /** Versões homologadas disponíveis para novas demandas. */
    public List<Document> options(UsuarioAtual user) {
        Permissao.PROTOCOL_VIEW.require(user);
        List<Document> out = new ArrayList<>();
        for (Document p : db.protocols.find(eq("versions.status", "HOMOLOGADA")).sort(ascending("code"))) {
            for (Document v : p.getList("versions", Document.class)) {
                if ("HOMOLOGADA".equals(v.getString("status"))) {
                    out.add(new Document("protocolId", p.getObjectId("_id")).append("code", p.getString("code"))
                            .append("title", p.getString("title")).append("version", v.getInteger("number"))
                            .append("requirements", v.get("requirements")));
                }
            }
        }
        return out;
    }

    public Document create(UsuarioAtual user, CorpoRequisicao b) {
        Permissao.PROTOCOL_MANAGE.require(user);
        String code = b.text("code", 3, 30);
        if (code != null && !CODE.matcher(code).matches()) b.reject("code", "Use letras maiúsculas, números e hífen (3 a 30).");
        String title = b.text("title", 3, 160);
        String description = b.optText("description", 2000);
        b.validate();
        if (db.protocols.find(eq("code", code)).first() != null) throw ExcecaoApi.conflict("Já existe um protocolo com este código.");
        Date now = new Date();
        Document protocol = new Document("_id", new ObjectId()).append("code", code).append("title", title)
                .append("description", description).append("currentVersion", null)
                .append("versions", List.of(emptyVersion(1, user, now)))
                .append("createdAt", now).append("updatedAt", now);
        db.protocols.insertOne(protocol);
        audit.record(user, "PROTOCOL_CREATED", "protocol", protocol.getObjectId("_id"), new Document("code", code));
        return protocol;
    }

    public Document newVersion(UsuarioAtual user, ObjectId id) {
        Permissao.PROTOCOL_MANAGE.require(user);
        Document p = require(id);
        List<Document> versions = p.getList("versions", Document.class);
        if (versions.stream().anyMatch(v -> "RASCUNHO".equals(v.getString("status")))) {
            throw ExcecaoApi.rule("Já existe uma versão em rascunho. Edite-a ou homologue-a antes de criar outra.");
        }
        Document last = versions.get(versions.size() - 1);
        int number = last.getInteger("number") + 1;
        Document draft = emptyVersion(number, user, new Date())
                .append("requirements", last.get("requirements"))
                .append("parameters", last.get("parameters"))
                .append("files", last.get("files"))
                .append("basedOn", last.getInteger("number"));
        long changed = db.protocols.updateOne(and(eq("_id", id), eq("versions.number", last.getInteger("number")),
                        Filters.not(elemMatch("versions", eq("status", "RASCUNHO")))),
                Updates.combine(Updates.push("versions", draft), Updates.set("updatedAt", new Date()))).getModifiedCount();
        if (changed == 0) throw ExcecaoApi.conflict("O protocolo foi alterado por outra pessoa. Recarregue a página.");
        audit.record(user, "PROTOCOL_VERSION_CREATED", "protocol", id, new Document("version", number));
        return require(id);
    }

    public Document updateDraft(UsuarioAtual user, ObjectId id, int number, CorpoRequisicao b) {
        Permissao.PROTOCOL_MANAGE.require(user);
        require(id);
        Document requirements = settings.parseRequirements(b.child("requirements"));
        List<Document> parameters = new ArrayList<>();
        for (CorpoRequisicao p : b.children("parameters", 50)) {
            String value = p.optText("value", 200);
            parameters.add(new Document("name", p.text("name", 2, 120)).append("value", value)
                    .append("unit", p.optText("unit", 20)).append("notes", p.optText("notes", 500))
                    .append("status", RegrasProtocolo.statusOf(value)));
        }
        String notes = b.optText("notes", 2000);
        b.validate();
        long changed = db.protocols.updateOne(
                and(eq("_id", id), elemMatch("versions", and(eq("number", number), eq("status", "RASCUNHO")))),
                Updates.combine(Updates.set("versions.$.requirements", requirements),
                        Updates.set("versions.$.parameters", parameters), Updates.set("versions.$.notes", notes),
                        Updates.set("versions.$.updatedAt", new Date()), Updates.set("updatedAt", new Date())))
                .getModifiedCount();
        if (changed == 0) throw ExcecaoApi.rule("Somente versões em rascunho podem ser editadas.");
        audit.record(user, "PROTOCOL_DRAFT_UPDATED", "protocol", id, new Document("version", number));
        return require(id);
    }

    public Document addFile(UsuarioAtual user, ObjectId id, int number, ArmazenamentoArquivos.Incoming upload) {
        Permissao.PROTOCOL_MANAGE.require(user);
        requireDraft(id, number);
        Document ref = files.store(upload, settings.allowedExtensions(),
                new Document("ownerType", "PROTOCOL").append("ownerId", id).append("version", number)
                        .append("uploadedBy", user.id()));
        ref.append("uploadedAt", new Date()).append("uploadedByName", user.name());
        long changed = db.protocols.updateOne(
                and(eq("_id", id), elemMatch("versions", and(eq("number", number), eq("status", "RASCUNHO")))),
                Updates.push("versions.$.files", ref)).getModifiedCount();
        if (changed == 0) files.discard(ref.getObjectId("fileId"));
        if (changed == 0) throw ExcecaoApi.rule("Somente versões em rascunho recebem arquivos.");
        audit.record(user, "PROTOCOL_FILE_ADDED", "protocol", id,
                new Document("version", number).append("file", ref.getString("name")).append("sha256", ref.getString("sha256")));
        return require(id);
    }

    public Document removeFile(UsuarioAtual user, ObjectId id, int number, ObjectId fileId) {
        Permissao.PROTOCOL_MANAGE.require(user);
        long changed = db.protocols.updateOne(
                and(eq("_id", id), elemMatch("versions", and(eq("number", number), eq("status", "RASCUNHO")))),
                Updates.pull("versions.$.files", new Document("fileId", fileId))).getModifiedCount();
        if (changed == 0) throw ExcecaoApi.rule("Somente arquivos de versões em rascunho podem ser removidos.");
        audit.record(user, "PROTOCOL_FILE_REMOVED", "protocol", id, new Document("version", number).append("fileId", fileId));
        return require(id);
    }

    public Document homologate(UsuarioAtual user, ObjectId id, int number, String justification) {
        Permissao.PROTOCOL_MANAGE.require(user);
        requireJustification(justification);
        Document version = requireDraft(id, number);
        List<String> blockers = RegrasProtocolo.homologationBlockers(version.getList("parameters", Document.class, List.of()));
        if (!blockers.isEmpty()) {
            throw new ExcecaoApi(422, "BUSINESS_RULE", String.join(" ", blockers),
                    Map.of("parameters", blockers.get(0)));
        }
        Date now = new Date();
        long changed = db.protocols.updateOne(
                and(eq("_id", id), elemMatch("versions", and(eq("number", number), eq("status", "RASCUNHO")))),
                Updates.combine(Updates.set("versions.$.status", "HOMOLOGADA"),
                        Updates.set("versions.$.homologatedAt", now), Updates.set("versions.$.homologatedBy", user.id()),
                        Updates.set("versions.$.homologatedByName", user.name()),
                        Updates.set("versions.$.justification", justification),
                        Updates.set("currentVersion", number), Updates.set("updatedAt", now))).getModifiedCount();
        if (changed == 0) throw ExcecaoApi.conflict("A versão foi alterada por outra pessoa. Recarregue a página.");
        audit.record(user, "PROTOCOL_HOMOLOGATED", "protocol", id, new Document("version", number).append("justification", justification));
        return require(id);
    }

    public Document retire(UsuarioAtual user, ObjectId id, int number, String justification) {
        Permissao.PROTOCOL_MANAGE.require(user);
        requireJustification(justification);
        Document p = require(id);
        Date now = new Date();
        long changed = db.protocols.updateOne(
                and(eq("_id", id), elemMatch("versions", and(eq("number", number), eq("status", "HOMOLOGADA")))),
                Updates.combine(Updates.set("versions.$.status", "RETIRADA"), Updates.set("versions.$.retiredAt", now),
                        Updates.set("versions.$.retiredByName", user.name()),
                        Updates.set("versions.$.retireJustification", justification), Updates.set("updatedAt", now)))
                .getModifiedCount();
        if (changed == 0) throw ExcecaoApi.rule("Somente versões homologadas podem ser retiradas.");
        if (Integer.valueOf(number).equals(p.getInteger("currentVersion"))) {
            Integer latest = p.getList("versions", Document.class).stream()
                    .filter(v -> "HOMOLOGADA".equals(v.getString("status")) && v.getInteger("number") != number)
                    .map(v -> v.getInteger("number")).max(Integer::compare).orElse(null);
            db.protocols.updateOne(eq("_id", id), Updates.set("currentVersion", latest));
        }
        audit.record(user, "PROTOCOL_RETIRED", "protocol", id, new Document("version", number).append("justification", justification));
        return require(id);
    }

    /** Versão específica para uso pelas demandas. */
    public Document version(ObjectId protocolId, int number) {
        Document p = db.protocols.find(eq("_id", protocolId)).first();
        if (p == null) return null;
        return p.getList("versions", Document.class).stream().filter(v -> v.getInteger("number") == number)
                .findFirst().map(v -> new Document(v).append("code", p.getString("code")).append("title", p.getString("title")))
                .orElse(null);
    }

    private Document requireDraft(ObjectId id, int number) {
        Document version = version(id, number);
        if (version == null) throw ExcecaoApi.notFound("Versão do protocolo");
        if (!"RASCUNHO".equals(version.getString("status"))) {
            throw ExcecaoApi.rule("Versão " + number + " está " + version.getString("status").toLowerCase() + " e não pode ser alterada.");
        }
        return version;
    }

    private Document require(ObjectId id) {
        Document p = db.protocols.find(eq("_id", id)).first();
        if (p == null) throw ExcecaoApi.notFound("Protocolo");
        return p;
    }

    private static Document emptyVersion(int number, UsuarioAtual user, Date now) {
        return new Document("number", number).append("status", "RASCUNHO")
                .append("requirements", new Document("technology", null).append("materials", List.of()).append("minVolume", null))
                .append("parameters", List.of()).append("files", List.of()).append("notes", null)
                .append("createdAt", now).append("createdBy", user.id()).append("createdByName", user.name());
    }

    private static void requireJustification(String justification) {
        if (justification == null) throw ExcecaoApi.validation(Map.of("justification", "Informe a justificativa."));
    }
}
