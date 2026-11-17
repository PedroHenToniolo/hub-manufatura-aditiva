package hub.demandas;

import com.mongodb.client.model.Updates;
import hub.administracao.Parametros;
import hub.arquivos.ArmazenamentoArquivos;
import hub.auditoria.Auditoria;
import hub.autenticacao.Perfil;
import hub.autenticacao.Permissao;
import hub.autenticacao.UsuarioAtual;
import hub.banco.BancoDados;
import hub.comum.CorpoRequisicao;
import hub.comum.ExcecaoApi;
import hub.comum.Json;
import hub.comum.Pagina;
import hub.protocolos.ServicoProtocolos;
import hub.recomendacao.ServicoRecomendacao;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.*;

/** Cadastro, consulta, arquivos versionados, ocorrências e evidências de demandas. */
public final class ServicoDemandas {
    public static final List<String> OCCURRENCE_TYPES = List.of("ATRASO", "FALHA_IMPRESSAO", "FALTA_MATERIAL", "EQUIPAMENTO", "LOGISTICA", "OUTRO");
    static final int MAX_FILES = 50;
    static final int MAX_EVIDENCE_PER_CYCLE = 20;
    private static final Pattern PATIENT_REF = Pattern.compile("^[A-Za-z0-9._-]{3,40}$");
    private static final Pattern LOOKS_LIKE_CPF = Pattern.compile("^\\d{11}$|^\\d{3}\\.\\d{3}\\.\\d{3}-\\d{2}$");
    private static final List<String> EDITABLE = List.of("RASCUNHO", "ABERTA");

    private final BancoDados db;
    private final Parametros settings;
    private final Auditoria audit;
    private final ArmazenamentoArquivos files;
    private final ServicoProtocolos protocols;
    private final ServicoRecomendacao matching;

    public ServicoDemandas(BancoDados db, Parametros settings, Auditoria audit, ArmazenamentoArquivos files, ServicoProtocolos protocols, ServicoRecomendacao matching) {
        this.db = db;
        this.settings = settings;
        this.audit = audit;
        this.files = files;
        this.protocols = protocols;
        this.matching = matching;
    }

    public record ListFilter(String q, StatusDemanda status, Prioridade priority, boolean overdue, boolean pendingFiles,
                             String view, Pagina page) {}

    public Document list(UsuarioAtual user, ListFilter f) {
        Permissao.DEMAND_VIEW.require(user);
        List<Bson> where = new ArrayList<>();
        if (f.q() != null) {
            Pattern p = Pattern.compile(Pattern.quote(f.q()), Pattern.CASE_INSENSITIVE);
            where.add(or(regex("code", p), regex("title", p), regex("assignedOrgName", p)));
        }
        if (f.status() != null) where.add(eq("status", f.status().name()));
        if (f.priority() != null) where.add(eq("priority", f.priority().name()));
        if (f.overdue()) {
            where.add(lt("dueDate", today()));
            where.add(nin("status", List.of("CONCLUIDA", "CANCELADA", "ENTREGA_REGISTRADA")));
        }
        if (f.pendingFiles()) {
            where.add(in("status", EDITABLE));
            where.add(elemMatch("files", eq("status", "PENDENTE")));
        }
        if ("producao".equals(f.view())) where.add(in("status", StatusDemanda.WITH_PARTNER));
        if ("qualidade".equals(f.view())) where.add(in("status", List.of("AGUARDANDO_INSPECAO", "RETRABALHO", "REPROVADA", "APROVADA")));
        Bson filter = where.isEmpty() ? new Document() : and(where);
        Bson sort = orderBy(ascending("finalRank"), descending("priorityRank"), ascending("dueDate"), ascending("code"));
        return f.page().query(db.demands, filter, sort, listProjection(), d -> Json.api(VisoesDemanda.labels(d)));
    }

    public Document get(UsuarioAtual user, ObjectId id) {
        Document d = require(id);
        VisoesDemanda.requireVisible(user, d);
        if (!Permissao.DEMAND_VIEW.allows(user)) return VisoesDemanda.forPartner(d, user);
        VisoesDemanda.labels(d).append("allowedActions", VisoesDemanda.actions(d, user));
        if ("RASCUNHO".equals(d.getString("status"))) d.append("openBlockers", RegrasDemanda.openBlockers(d, selectedVersion(d)));
        if ("ABERTA".equals(d.getString("status"))) d.append("assignBlockers", RegrasDemanda.fileBlockers(d));
        d.append("protocolUpdate", protocolUpdate(d));
        return d;
    }

    public Document create(UsuarioAtual user, CorpoRequisicao b) {
        Permissao.DEMAND_EDIT.require(user);
        Document fields = draftFields(b, null);
        b.validate();
        Date now = new Date();
        int year = Year.now(ServicoRecomendacao.ZONE).getValue();
        String code = String.format("DEM-%d-%04d", year, db.nextSequence("demand-" + year));
        Document d = new Document("_id", new ObjectId()).append("code", code).append("status", StatusDemanda.RASCUNHO.name())
                .append("finalRank", 0).append("version", 0)
                .append("files", List.of()).append("assignments", List.of()).append("productionCycle", 0)
                .append("productionReports", List.of()).append("evidence", List.of()).append("inspections", List.of())
                .append("occurrences", List.of()).append("delivery", null)
                .append("assignedOrgId", null).append("assignedOrgName", null).append("assignedPrinterId", null)
                .append("createdAt", now).append("createdBy", user.id()).append("createdByName", user.name()).append("updatedAt", now);
        d.putAll(fields);
        if (d.get("responsibleUserId") == null) d.append("responsibleUserId", user.id()).append("responsibleName", user.name());
        d.append("history", List.of(VisoesDemanda.history(null, "Demanda criada (rascunho)", null, StatusDemanda.RASCUNHO,
                user, null, null, new Document("code", code))));
        db.demands.insertOne(d);
        audit.record(user, "DEMAND_CREATED", "demand", d.getObjectId("_id"), new Document("code", code));
        return get(user, d.getObjectId("_id"));
    }

    public Document update(UsuarioAtual user, ObjectId id, CorpoRequisicao b) {
        Permissao.DEMAND_EDIT.require(user);
        Document d = require(id);
        if (!EDITABLE.contains(d.getString("status"))) {
            throw ExcecaoApi.rule("A demanda só pode ser editada em rascunho ou aberta. Depois da atribuição, os dados ficam congelados para rastreabilidade.");
        }
        Document fields = draftFields(b, d);
        b.validate();
        if (sameProtocol(fields.get("protocol", Document.class), d.get("protocol", Document.class))) {
            fields.put("protocol", d.get("protocol"));
        }
        Map<String, Object> changes = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : fields.entrySet()) {
            if (!Objects.equals(e.getValue(), d.get(e.getKey()))) {
                boolean sensitive = List.of("patientRef", "internalNotes").contains(e.getKey());
                Object from = d.get(e.getKey()), to = e.getValue();
                if ("protocol".equals(e.getKey())) {
                    from = protocolLabel((Document) from);
                    to = protocolLabel((Document) to);
                }
                changes.put(e.getKey(), sensitive ? "(alterado)" : new Document("from", from).append("to", to));
            }
        }
        if (changes.isEmpty()) return get(user, id);
        if ("ABERTA".equals(d.getString("status")) && changes.containsKey("protocol")) {
            Document version = selectedVersion(new Document("protocol", fields.get("protocol")));
            if (version == null) throw ExcecaoApi.rule("Demandas abertas precisam de um protocolo homologado.");
            fields.put("protocol", snapshotProtocol(fields.get("protocol", Document.class), version));
        }
        List<Bson> sets = new ArrayList<>();
        fields.forEach((k, v) -> sets.add(Updates.set(k, v)));
        sets.add(Updates.set("updatedAt", new Date()));
        sets.add(Updates.inc("version", 1));
        sets.add(Updates.push("history", VisoesDemanda.history(null, "Dados da demanda alterados", null, null, user, null,
                null, new Document("changes", new Document(changes)))));
        updateGuarded(d, Updates.combine(sets));
        audit.record(user, "DEMAND_UPDATED", "demand", id, new Document("fields", new ArrayList<>(changes.keySet())));
        return get(user, id);
    }

    public Document uploadFile(UsuarioAtual user, ObjectId id, ArmazenamentoArquivos.Incoming upload, String logicalName) {
        Permissao.DEMAND_EDIT.require(user);
        Document d = require(id);
        if (!EDITABLE.contains(d.getString("status"))) {
            throw ExcecaoApi.rule("Arquivos só podem ser enviados com a demanda em rascunho ou aberta.");
        }
        if (d.getList("files", Document.class, List.of()).size() >= MAX_FILES) {
            throw ExcecaoApi.rule("Limite de " + MAX_FILES + " versões de arquivo por demanda atingido.");
        }
        Document ref = files.store(upload, settings.allowedExtensions(),
                new Document("ownerType", "DEMAND").append("ownerId", id).append("kind", "FABRICACAO").append("uploadedBy", user.id()));
        String name = logicalName == null ? ref.getString("name") : logicalName;
        List<Document> list = d.getList("files", Document.class, List.of());
        int version = list.stream().filter(f -> name.equals(f.getString("name")))
                .mapToInt(f -> f.getInteger("version")).max().orElse(0) + 1;
        Document entry = new Document("fileId", ref.getObjectId("fileId")).append("name", name).append("version", version)
                .append("originalFilename", ref.getString("name")).append("sha256", ref.getString("sha256"))
                .append("size", ref.get("size")).append("status", "PENDENTE")
                .append("uploadedAt", new Date()).append("uploadedBy", user.id()).append("uploadedByName", user.name());
        List<Document> updated = new ArrayList<>();
        for (Document f : list) {
            Document copy = new Document(f);
            if (name.equals(f.getString("name")) && !"SUBSTITUIDO".equals(f.getString("status"))) {
                copy.put("status", "SUBSTITUIDO");
                copy.put("replacedAt", new Date());
            }
            updated.add(copy);
        }
        updated.add(entry);
        updateGuardedOrDiscard(d, Updates.combine(Updates.set("files", updated), Updates.set("updatedAt", new Date()), Updates.inc("version", 1),
                Updates.push("history", VisoesDemanda.history(null, "Arquivo enviado", null, null, user, null, null,
                        new Document("file", name).append("version", version).append("sha256", ref.getString("sha256"))))),
                ref.getObjectId("fileId"));
        audit.record(user, "DEMAND_FILE_UPLOADED", "demand", id,
                new Document("file", name).append("version", version).append("sha256", ref.getString("sha256")));
        return get(user, id);
    }

    public Document homologateFile(UsuarioAtual user, ObjectId id, ObjectId fileId, String note) {
        Permissao.FILE_HOMOLOGATE.require(user);
        Document d = require(id);
        if (!EDITABLE.contains(d.getString("status"))) throw ExcecaoApi.rule("A demanda não está em rascunho ou aberta.");
        List<Document> list = d.getList("files", Document.class, List.of());
        Document target = list.stream().filter(f -> fileId.equals(f.getObjectId("fileId"))).findFirst()
                .orElseThrow(() -> ExcecaoApi.notFound("Arquivo"));
        if (!"PENDENTE".equals(target.getString("status"))) throw ExcecaoApi.rule("Somente arquivos pendentes podem ser homologados.");
        int index = list.indexOf(target);
        Date now = new Date();
        updateGuarded(d, Updates.combine(
                Updates.set("files." + index + ".status", "HOMOLOGADO"), Updates.set("files." + index + ".homologatedAt", now),
                Updates.set("files." + index + ".homologatedBy", user.id()), Updates.set("files." + index + ".homologatedByName", user.name()),
                Updates.set("files." + index + ".homologationNote", note), Updates.set("updatedAt", now), Updates.inc("version", 1),
                Updates.push("history", VisoesDemanda.history(null, "Arquivo homologado", null, null, user, note, null,
                        new Document("file", target.getString("name")).append("version", target.getInteger("version"))
                                .append("sha256", target.getString("sha256"))))));
        audit.record(user, "DEMAND_FILE_HOMOLOGATED", "demand", id,
                new Document("file", target.getString("name")).append("version", target.getInteger("version")));
        return get(user, id);
    }

    public Document matches(UsuarioAtual user, ObjectId id) {
        Permissao.MATCHING_VIEW.require(user);
        Document d = require(id);
        if (!"ABERTA".equals(d.getString("status"))) {
            throw ExcecaoApi.rule("A recomendação de parceiros está disponível apenas para demandas abertas.");
        }
        return matching.toApi(matching.match(d), d);
    }

    public Document addOccurrence(UsuarioAtual user, ObjectId id, CorpoRequisicao b) {
        Document d = require(id);
        VisoesDemanda.requireVisible(user, d);
        boolean partner = !Permissao.DEMAND_OCCURRENCE.allows(user);
        if (partner && !VisoesDemanda.isCurrentPartner(d, user.organizationId())) throw ExcecaoApi.forbidden();
        if (StatusDemanda.valueOf(d.getString("status")).isFinal()) throw ExcecaoApi.rule("Demanda encerrada não recebe ocorrências.");
        String type = b.text("type", 3, 30);
        if (type != null && !OCCURRENCE_TYPES.contains(type)) b.reject("type", "Tipo de ocorrência inválido.");
        String description = b.text("description", 5, 2000);
        b.validate();
        ObjectId org = d.getObjectId("assignedOrgId");
        Document occurrence = new Document("_id", new ObjectId()).append("type", type).append("description", description)
                .append("at", new Date()).append("by", user.id()).append("byName", user.name())
                .append("fromPartner", partner).append("organizationId", org);
        updateGuarded(d, Updates.combine(Updates.push("occurrences", occurrence), Updates.set("updatedAt", new Date()), Updates.inc("version", 1),
                Updates.push("history", VisoesDemanda.history(null, "Ocorrência registrada", null, null, user, null, org,
                        new Document("type", type)))));
        audit.record(user, "DEMAND_OCCURRENCE", "demand", id, new Document("type", type));
        return get(user, id);
    }

    /** Evidência de produção (parceiro, em produção) ou de inspeção (responsável técnico, aguardando inspeção). */
    public Document uploadEvidence(UsuarioAtual user, ObjectId id, ArmazenamentoArquivos.Incoming upload, String kind, String description) {
        Document d = require(id);
        VisoesDemanda.requireVisible(user, d);
        String status = d.getString("status");
        ObjectId org = d.getObjectId("assignedOrgId");
        if ("PRODUCAO".equals(kind)) {
            if (!VisoesDemanda.isCurrentPartner(d, user.organizationId())) throw ExcecaoApi.forbidden();
            if (!"EM_PRODUCAO".equals(status)) throw ExcecaoApi.rule("Evidências de produção são enviadas durante a produção.");
        } else if ("INSPECAO".equals(kind)) {
            Permissao.INSPECTION_RECORD.require(user);
            if (!"AGUARDANDO_INSPECAO".equals(status)) throw ExcecaoApi.rule("Evidências de inspeção são enviadas com a peça aguardando inspeção.");
        } else {
            throw ExcecaoApi.validation(Map.of("kind", "Tipo de evidência inválido."));
        }
        int cycle = d.getInteger("productionCycle", 0);
        long sameCycle = d.getList("evidence", Document.class, List.of()).stream()
                .filter(e -> kind.equals(e.getString("kind")) && e.getInteger("cycle", -1) == cycle).count();
        if (sameCycle >= MAX_EVIDENCE_PER_CYCLE) {
            throw ExcecaoApi.rule("Limite de " + MAX_EVIDENCE_PER_CYCLE + " evidências deste tipo por ciclo atingido.");
        }
        Document ref = files.store(upload, settings.allowedExtensions(),
                new Document("ownerType", "DEMAND").append("ownerId", id).append("kind", kind).append("uploadedBy", user.id()));
        Document evidence = ref.append("kind", kind).append("description", description)
                .append("cycle", cycle).append("organizationId", org)
                .append("uploadedAt", new Date()).append("uploadedBy", user.id()).append("uploadedByName", user.name());
        updateGuardedOrDiscard(d, Updates.combine(Updates.push("evidence", evidence), Updates.set("updatedAt", new Date()), Updates.inc("version", 1),
                Updates.push("history", VisoesDemanda.history(null, "Evidência anexada", null, null, user, null, org,
                        new Document("kind", kind).append("file", ref.getString("name")).append("sha256", ref.getString("sha256"))))),
                ref.getObjectId("fileId"));
        audit.record(user, "DEMAND_EVIDENCE_UPLOADED", "demand", id, new Document("kind", kind).append("sha256", ref.getString("sha256")));
        return get(user, id);
    }

    public Document partnerJobs(UsuarioAtual user, String view, Pagina page) {
        if (!user.has(Perfil.PARTNER) || user.organizationId() == null) throw ExcecaoApi.forbidden();
        ObjectId org = user.organizationId();
        Bson filter = switch (view == null ? "ativos" : view) {
            case "solicitacoes" -> and(eq("assignedOrgId", org), eq("status", "AGUARDANDO_ACEITE"));
            case "ativos" -> and(eq("assignedOrgId", org), in("status", List.of("ATRIBUIDA", "EM_PRODUCAO", "AGUARDANDO_INSPECAO", "RETRABALHO", "REPROVADA")));
            case "historico" -> and(eq("assignments.organizationId", org),
                    or(ne("assignedOrgId", org), in("status", List.of("APROVADA", "ENTREGA_REGISTRADA", "CONCLUIDA", "CANCELADA"))));
            default -> throw ExcecaoApi.badRequest("Visão inválida.");
        };
        return page.query(db.demands, filter, orderBy(descending("priorityRank"), ascending("dueDate")),
                listProjection().append("assignments", 1), d -> Json.api(VisoesDemanda.forPartner(d, user)));
    }

    // ---- apoio ------------------------------------------------------------------------------

    Document require(ObjectId id) {
        Document d = db.demands.find(eq("_id", id)).first();
        if (d == null) throw ExcecaoApi.notFound("Demanda");
        return d;
    }

    /** Atualização condicionada à versão lida, para não sobrescrever alteração concorrente. */
    void updateGuarded(Document d, Bson update) {
        long changed = db.demands.updateOne(and(eq("_id", d.getObjectId("_id")), eq("version", d.getInteger("version")),
                eq("status", d.getString("status"))), update).getModifiedCount();
        if (changed == 0) throw ExcecaoApi.conflict("A demanda foi alterada por outra pessoa. Recarregue a página e tente novamente.");
    }

    private void updateGuardedOrDiscard(Document d, Bson update, ObjectId storedFile) {
        try {
            updateGuarded(d, update);
        } catch (RuntimeException e) {
            files.discard(storedFile);
            throw e;
        }
    }

    Document selectedVersion(Document d) {
        Document p = d.get("protocol", Document.class);
        if (p == null || p.getObjectId("protocolId") == null) return null;
        return protocols.version(p.getObjectId("protocolId"), p.getInteger("version"));
    }

    /** Cópia congelada da versão do protocolo (ADR-007). */
    static Document snapshotProtocol(Document selection, Document version) {
        return new Document(selection).append("code", version.getString("code")).append("title", version.getString("title"))
                .append("snapshot", new Document("requirements", version.get("requirements"))
                        .append("parameters", version.get("parameters")).append("files", version.get("files"))
                        .append("homologatedAt", version.get("homologatedAt")).append("homologatedByName", version.get("homologatedByName"))
                        .append("frozenAt", new Date()));
    }

    private static String protocolLabel(Document p) {
        return p == null ? null : p.getString("code") + " v" + p.getInteger("version");
    }

    private static boolean sameProtocol(Document a, Document b) {
        if (a == null || b == null) return a == b;
        return Objects.equals(a.get("protocolId"), b.get("protocolId")) && Objects.equals(a.get("version"), b.get("version"));
    }

    private Document protocolUpdate(Document d) {
        Document p = d.get("protocol", Document.class);
        if (p == null || p.getObjectId("protocolId") == null) return null;
        Document protocol = db.protocols.find(eq("_id", p.getObjectId("protocolId"))).projection(new Document("currentVersion", 1)).first();
        Integer latest = protocol == null ? null : protocol.getInteger("currentVersion");
        if (latest == null || latest <= p.getInteger("version")) return null;
        return new Document("latestVersion", latest).append("message",
                "Existe a versão " + latest + " homologada deste protocolo. Esta demanda continua vinculada à versão "
                        + p.getInteger("version") + " até que alguém altere explicitamente.");
    }

    private Document draftFields(CorpoRequisicao b, Document existing) {
        Document f = new Document();
        f.append("title", b.text("title", 3, 160));
        f.append("technicalDescription", b.text("technicalDescription", 10, 4000));
        f.append("quantity", b.integer("quantity", 1, 500));
        Prioridade priority = b.enumOf("priority", Prioridade.class);
        f.append("priority", priority == null ? null : priority.name()).append("priorityRank", priority == null ? 0 : priority.rank);
        LocalDate due = b.optDate("dueDate");
        if (due != null && due.isBefore(LocalDate.now(ServicoRecomendacao.ZONE)) && (existing == null || !due.toString().equals(existing.getString("dueDate")))) {
            b.reject("dueDate", "O prazo não pode estar no passado.");
        }
        if (due == null && existing != null && !"RASCUNHO".equals(existing.getString("status"))) {
            b.reject("dueDate", "Demandas abertas precisam de prazo.");
        }
        f.append("dueDate", due == null ? null : due.toString());
        String patientRef = b.optText("patientRef", 40);
        if (patientRef != null && (!PATIENT_REF.matcher(patientRef).matches() || LOOKS_LIKE_CPF.matcher(patientRef).matches())) {
            b.reject("patientRef", "Use somente o identificador interno da AACD (letras, números, - . _), sem nome, CPF ou dado clínico.");
        }
        f.append("patientRef", patientRef);
        f.append("requirements", settings.parseRequirements(b.child("requirements")));
        f.append("internalNotes", b.optText("internalNotes", 2000));
        f.append("protocol", protocolSelection(b, existing == null ? null : existing.get("protocol", Document.class)));
        String responsible = b.optText("responsibleUserId", 24);
        if (responsible != null) {
            Document r = ObjectId.isValid(responsible) ? db.users.find(and(eq("_id", new ObjectId(responsible)),
                    eq("active", true), eq("roles", Perfil.AACD_STAFF.name()))).first() : null;
            if (r == null) b.reject("responsibleUserId", "Responsável deve ser um usuário ativo da equipe AACD.");
            else f.append("responsibleUserId", r.getObjectId("_id")).append("responsibleName", r.getString("name"));
        } else if (existing != null) {
            f.append("responsibleUserId", existing.get("responsibleUserId")).append("responsibleName", existing.get("responsibleName"));
        }
        return f;
    }

    /** Nova seleção precisa ser homologada; manter a versão atual é sempre permitido (mesmo se retirada depois). */
    private Document protocolSelection(CorpoRequisicao b, Document current) {
        String protocolId = b.optText("protocolId", 24);
        Integer version = b.optInteger("protocolVersion", 1, 10_000);
        if (protocolId == null) return null;
        if (!ObjectId.isValid(protocolId) || version == null) {
            b.reject("protocolId", "Selecione protocolo e versão.");
            return null;
        }
        if (current != null && new ObjectId(protocolId).equals(current.getObjectId("protocolId"))
                && version.equals(current.getInteger("version"))) {
            return current;
        }
        Document v = protocols.version(new ObjectId(protocolId), version);
        if (v == null || !"HOMOLOGADA".equals(v.getString("status"))) {
            b.reject("protocolId", "Selecione uma versão de protocolo homologada.");
            return null;
        }
        return new Document("protocolId", new ObjectId(protocolId)).append("version", version)
                .append("code", v.getString("code")).append("title", v.getString("title"));
    }

    private static Document listProjection() {
        return new Document("code", 1).append("title", 1).append("status", 1).append("priority", 1).append("dueDate", 1)
                .append("quantity", 1).append("assignedOrgId", 1).append("assignedOrgName", 1).append("updatedAt", 1)
                .append("requirements", 1).append("protocol.code", 1).append("protocol.version", 1).append("demo", 1)
                .append("productionCycle", 1);
    }

    static String today() { return LocalDate.now(ServicoRecomendacao.ZONE).toString(); }
}
