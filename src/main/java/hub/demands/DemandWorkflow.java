package hub.demands;

import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.Updates;
import hub.audit.Audit;
import hub.auth.CurrentUser;
import hub.common.ApiException;
import hub.common.Body;
import hub.common.Db;
import hub.matching.Matcher;
import hub.matching.MatchingService;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static com.mongodb.client.model.Filters.*;

/**
 * Executa transições da máquina de estados. Cada transição: autoriza (ator + estado), valida
 * pré-requisitos e evidências, aplica atualização condicionada a status+versão e grava histórico.
 */
public final class DemandWorkflow {
    private final Db db;
    private final Audit audit;
    private final DemandService demands;
    private final MatchingService matching;

    public DemandWorkflow(Db db, Audit audit, DemandService demands, MatchingService matching) {
        this.db = db;
        this.audit = audit;
        this.demands = demands;
        this.matching = matching;
    }

    /** Mudanças específicas de cada ação, acumuladas antes da gravação. */
    private static final class Change {
        final List<Bson> updates = new ArrayList<>();
        final Document data = new Document();
        ObjectId reservedPrinter;
        ObjectId organizationAfter;
        boolean clearsAssignment;
    }

    public Document transition(CurrentUser user, ObjectId id, DemandAction action, Body b) {
        Document d = demands.require(id);
        DemandViews.requireVisible(user, d);
        DemandStatus current = DemandStatus.valueOf(d.getString("status"));
        ObjectId assignedOrg = d.getObjectId("assignedOrgId");
        DemandStatus next = DemandStateMachine.authorize(action, current, user, assignedOrg);
        String justification = action.requiresJustification ? b.text("justification", 5, 2000) : b.optText("justification", 2000);

        Change change = new Change();
        change.organizationAfter = assignedOrg;
        switch (action) {
            case OPEN -> open(d, change);
            case ASSIGN -> assign(d, b, user, change);
            case WITHDRAW, RETURN, REOPEN, CANCEL -> endAssignment(d, action, user, justification, change);
            case REFUSE -> respond(d, false, user, justification, change);
            case ACCEPT -> respond(d, true, user, justification, change);
            case START, RESTART -> change.updates.add(Updates.inc("productionCycle", 1));
            case FINISH_PRODUCTION -> finishProduction(d, b, user, change);
            case APPROVE, REWORK, REJECT -> inspect(d, action, next, b, user, justification, change);
            case REGISTER_DELIVERY -> delivery(b, user, change);
            case COMPLETE -> complete(d, change);
        }
        b.validate();

        Date now = new Date();
        List<Bson> updates = new ArrayList<>(change.updates);
        updates.add(Updates.set("status", next.name()));
        updates.add(Updates.set("finalRank", next.isFinal() ? 1 : 0));
        updates.add(Updates.set("updatedAt", now));
        updates.add(Updates.inc("version", 1));
        if (change.clearsAssignment) {
            updates.add(Updates.set("assignedOrgId", null));
            updates.add(Updates.set("assignedOrgName", null));
            updates.add(Updates.set("assignedPrinterId", null));
        }
        ObjectId historyOrg = change.organizationAfter != null ? change.organizationAfter : assignedOrg;
        updates.add(Updates.push("history", DemandViews.history(action, null, current, next, user, justification, historyOrg, change.data)));

        long changed = db.demands.updateOne(and(eq("_id", id), eq("status", current.name()), eq("version", d.getInteger("version"))),
                Updates.combine(updates)).getModifiedCount();
        if (changed == 0) {
            if (change.reservedPrinter != null) release(change.reservedPrinter, id);
            throw ApiException.conflict("A demanda foi alterada por outra pessoa. Recarregue a página e tente novamente.");
        }
        if (action.releasesPrinter && d.getObjectId("assignedPrinterId") != null) release(d.getObjectId("assignedPrinterId"), id);
        audit.record(user, "DEMAND_" + action.name(), "demand", id,
                new Document("code", d.getString("code")).append("from", current.name()).append("to", next.name())
                        .append("justification", justification));
        return demands.get(user, id);
    }

    private void open(Document d, Change change) {
        Document version = demands.selectedVersion(d);
        List<String> blockers = DemandRules.openBlockers(d, version);
        if (!blockers.isEmpty()) throw blocked(blockers);
        Document snapshot = DemandService.snapshotProtocol(d.get("protocol", Document.class), version);
        change.updates.add(Updates.set("protocol", snapshot));
        change.updates.add(Updates.set("requirements", effectiveRequirements(d.get("requirements", Document.class),
                version.get("requirements", Document.class))));
        change.updates.add(Updates.set("openedAt", new Date()));
        change.data.append("protocol", snapshot.getString("code") + " v" + snapshot.getInteger("version"));
    }

    /** Requisitos da demanda prevalecem; o que estiver vazio herda do protocolo. */
    static Document effectiveRequirements(Document demand, Document protocol) {
        Document d = demand == null ? new Document() : demand;
        Document p = protocol == null ? new Document() : protocol;
        List<String> materials = d.getList("materials", String.class, List.of());
        return new Document("technology", d.getString("technology") != null ? d.getString("technology") : p.getString("technology"))
                .append("materials", !materials.isEmpty() ? materials : p.getList("materials", String.class, List.of()))
                .append("minVolume", d.get("minVolume") != null ? d.get("minVolume") : p.get("minVolume"));
    }

    private void assign(Document d, Body b, CurrentUser user, Change change) {
        String printerRaw = b.text("printerId", 24, 24);
        String note = b.optText("note", 1000);
        b.validate();
        if (!ObjectId.isValid(printerRaw)) throw ApiException.validation(Map.of("printerId", "Impressora inválida."));
        List<String> fileBlockers = DemandRules.fileBlockers(d);
        if (!fileBlockers.isEmpty()) throw blocked(fileBlockers);
        ObjectId printerId = new ObjectId(printerRaw);

        Matcher.MatchResult result = matching.match(d);
        Document recommendation = null;
        for (int i = 0; i < result.ranked().size(); i++) {
            if (printerId.equals(result.ranked().get(i).candidate().printerId())) {
                recommendation = MatchingService.ranked(result.ranked().get(i), i + 1).append("totalCandidates", result.ranked().size());
            }
        }
        if (recommendation == null) {
            List<String> reasons = result.excluded().stream().filter(e -> printerId.equals(e.candidate().printerId()))
                    .findFirst().map(Matcher.Excluded::reasons).orElse(List.of("Impressora não encontrada na rede."));
            throw blocked(reasons.stream().map(r -> "Candidato não atende aos critérios obrigatórios: " + r).toList());
        }
        Document reserved = db.printers.findOneAndUpdate(
                and(eq("_id", printerId), eq("reservedFor", null), eq("status", "DISPONIVEL")),
                Updates.combine(Updates.set("reservedFor", d.getObjectId("_id")), Updates.set("reservedAt", new Date())),
                new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER));
        if (reserved == null) throw ApiException.conflict("Esta impressora acabou de ser reservada para outra demanda. Atualize a recomendação.");
        change.reservedPrinter = printerId;

        ObjectId orgId = reserved.getObjectId("organizationId");
        String orgName = recommendation.getString("organizationName");
        Document protocol = d.get("protocol", Document.class);
        List<Document> frozenFiles = DemandRules.currentFiles(d).stream().map(f -> new Document("fileId", f.getObjectId("fileId"))
                .append("name", f.getString("name")).append("version", f.getInteger("version"))
                .append("sha256", f.getString("sha256")).append("size", f.get("size"))).toList();
        Document assignment = new Document("organizationId", orgId).append("organizationName", orgName)
                .append("printerId", printerId).append("printerName", reserved.getString("name"))
                .append("recommendation", recommendation).append("assignedBy", user.id()).append("assignedByName", user.name())
                .append("assignedAt", new Date()).append("note", note).append("files", frozenFiles)
                .append("protocol", new Document("code", protocol.getString("code")).append("version", protocol.getInteger("version")))
                .append("response", null).append("endedAt", null).append("endReason", null);
        change.updates.add(Updates.push("assignments", assignment));
        change.updates.add(Updates.set("assignedOrgId", orgId));
        change.updates.add(Updates.set("assignedOrgName", orgName));
        change.updates.add(Updates.set("assignedPrinterId", printerId));
        change.organizationAfter = orgId;
        change.data.append("organization", orgName).append("printer", reserved.getString("name"))
                .append("score", recommendation.get("score")).append("position", recommendation.get("position"))
                .append("files", frozenFiles.stream().map(f -> f.getString("name") + " v" + f.getInteger("version")
                        + " (sha256 " + f.getString("sha256").substring(0, 12) + "…)").toList())
                .append("protocol", protocol.getString("code") + " v" + protocol.getInteger("version"));
    }

    private void respond(Document d, boolean accepted, CurrentUser user, String justification, Change change) {
        int last = lastIndex(d);
        change.updates.add(Updates.set("assignments." + last + ".response", new Document("accepted", accepted)
                .append("by", user.id()).append("byName", user.name()).append("at", new Date()).append("justification", justification)));
        if (!accepted) {
            change.updates.add(Updates.set("assignments." + last + ".endedAt", new Date()));
            change.updates.add(Updates.set("assignments." + last + ".endReason", "RECUSADA"));
            change.clearsAssignment = true;
        }
    }

    private void endAssignment(Document d, DemandAction action, CurrentUser user, String justification, Change change) {
        if (d.getObjectId("assignedOrgId") == null) return;
        int last = lastIndex(d);
        change.updates.add(Updates.set("assignments." + last + ".endedAt", new Date()));
        change.updates.add(Updates.set("assignments." + last + ".endReason", action.name()));
        change.updates.add(Updates.set("assignments." + last + ".endedByName", user.name()));
        change.clearsAssignment = true;
        if (action == DemandAction.CANCEL) change.updates.add(Updates.set("cancelledAt", new Date()));
    }

    private void finishProduction(Document d, Body b, CurrentUser user, Change change) {
        boolean followed = b.bool("parametersFollowed", false);
        if (!followed) b.reject("parametersFollowed", "Confirme que foram usados exatamente os arquivos e parâmetros autorizados.");
        String materialLot = b.optText("materialLot", 80);
        String notes = b.optText("notes", 2000);
        Integer quantityProduced = b.integer("quantityProduced", 1, 500);
        b.validate();
        int cycle = d.getInteger("productionCycle", 0);
        List<Document> evidence = d.getList("evidence", Document.class, List.of()).stream()
                .filter(e -> "PRODUCAO".equals(e.getString("kind")) && e.getInteger("cycle", -1) == cycle).toList();
        Document last = DemandViews.lastAssignment(d);
        change.updates.add(Updates.push("productionReports", new Document("cycle", cycle)
                .append("organizationId", d.getObjectId("assignedOrgId")).append("printerName", last.getString("printerName"))
                .append("files", last.get("files")).append("protocol", last.get("protocol"))
                .append("materialLot", materialLot).append("quantityProduced", quantityProduced).append("notes", notes)
                .append("parametersFollowed", true).append("evidenceCount", evidence.size())
                .append("by", user.id()).append("byName", user.name()).append("at", new Date())));
        change.data.append("cycle", cycle).append("quantityProduced", quantityProduced).append("materialLot", materialLot);
    }

    private void inspect(Document d, DemandAction action, DemandStatus next, Body b, CurrentUser user, String justification, Change change) {
        List<InspectionRules.CheckItem> checklist = new ArrayList<>();
        List<Document> stored = new ArrayList<>();
        for (Body item : b.children("checklist", 60)) {
            String name = item.text("item", 2, 160);
            String observed = item.optText("observed", 300);
            InspectionRules.Result result = item.enumOf("result", InspectionRules.Result.class);
            if (name != null && result != null) {
                checklist.add(new InspectionRules.CheckItem(name, observed, result));
                stored.add(new Document("item", name).append("observed", observed).append("result", result.name()));
            }
        }
        b.validate();
        int cycle = d.getInteger("productionCycle", 0);
        List<Document> evidence = d.getList("evidence", Document.class, List.of()).stream()
                .filter(e -> "INSPECAO".equals(e.getString("kind")) && e.getInteger("cycle", -1) == cycle).toList();
        if (action == DemandAction.APPROVE) {
            Document snapshot = d.get("protocol", Document.class).get("snapshot", Document.class);
            List<String> required = snapshot.getList("parameters", Document.class, List.of()).stream()
                    .map(p -> p.getString("name")).toList();
            List<String> blockers = InspectionRules.approvalBlockers(required, checklist, evidence.size());
            if (!blockers.isEmpty()) throw blocked(blockers);
        }
        Document last = DemandViews.lastAssignment(d);
        change.updates.add(Updates.push("inspections", new Document("_id", new ObjectId()).append("cycle", cycle)
                .append("organizationId", d.getObjectId("assignedOrgId")).append("result", next.name())
                .append("checklist", stored).append("evidence", evidence.stream().map(e -> new Document("fileId", e.get("fileId"))
                        .append("name", e.get("name")).append("sha256", e.get("sha256"))).toList())
                .append("files", last == null ? List.of() : last.get("files"))
                .append("protocol", last == null ? null : last.get("protocol"))
                .append("justification", justification).append("inspector", user.id()).append("inspectorName", user.name())
                .append("at", new Date())));
        change.data.append("cycle", cycle).append("result", next.name()).append("evidenceCount", evidence.size())
                .append("nonConforming", checklist.stream().filter(c -> c.result() != InspectionRules.Result.CONFORME)
                        .map(InspectionRules.CheckItem::item).toList());
    }

    private void delivery(Body b, CurrentUser user, Change change) {
        LocalDate deliveredOn = b.date("deliveredOn");
        if (deliveredOn != null && deliveredOn.isAfter(LocalDate.now(MatchingService.ZONE))) {
            b.reject("deliveredOn", "A data de entrega não pode estar no futuro.");
        }
        String destination = b.text("destination", 2, 160);
        String notes = b.optText("notes", 1000);
        b.validate();
        change.updates.add(Updates.set("delivery", new Document("deliveredOn", deliveredOn.toString())
                .append("destination", destination).append("notes", notes)
                .append("registeredBy", user.id()).append("registeredByName", user.name()).append("at", new Date())));
        change.data.append("deliveredOn", deliveredOn.toString()).append("destination", destination);
    }

    private void complete(Document d, Change change) {
        List<String> blockers = DemandRules.completeBlockers(d);
        if (!blockers.isEmpty()) throw blocked(blockers);
        change.updates.add(Updates.set("completedAt", new Date()));
    }

    /** Libera a impressora só se ela ainda estiver reservada para esta demanda. */
    private void release(ObjectId printerId, ObjectId demandId) {
        db.printers.updateOne(and(eq("_id", printerId), eq("reservedFor", demandId)),
                Updates.combine(Updates.set("reservedFor", null), Updates.unset("reservedAt")));
    }

    /** Verificação de consistência na inicialização (ADR-005): reservas sem trabalho correspondente são liberadas. */
    public int releaseOrphanReservations() {
        int released = 0;
        for (Document p : db.printers.find(ne("reservedFor", null))) {
            Document d = db.demands.find(and(eq("_id", p.getObjectId("reservedFor")), eq("assignedPrinterId", p.getObjectId("_id")),
                    in("status", List.of("AGUARDANDO_ACEITE", "ATRIBUIDA", "EM_PRODUCAO", "AGUARDANDO_INSPECAO", "RETRABALHO")))).first();
            if (d == null) {
                release(p.getObjectId("_id"), p.getObjectId("reservedFor"));
                released++;
            }
        }
        return released;
    }

    private static int lastIndex(Document d) {
        return d.getList("assignments", Document.class, List.of()).size() - 1;
    }

    private static ApiException blocked(List<String> blockers) {
        return new ApiException(422, "BUSINESS_RULE", String.join(" ", blockers), Map.of("blockers", String.join("\n", blockers)));
    }
}
