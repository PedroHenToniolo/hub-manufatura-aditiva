package hub.orgs;

import com.mongodb.client.model.Aggregates;
import com.mongodb.client.model.Facet;
import com.mongodb.client.model.Updates;
import hub.admin.Settings;
import hub.audit.Audit;
import hub.auth.CurrentUser;
import hub.auth.Permission;
import hub.common.ApiException;
import hub.common.Db;
import hub.common.FieldCipher;
import hub.common.Json;
import hub.common.Page;
import hub.demands.DemandStatus;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.ascending;

/** Visão da AACD sobre a rede: parceiros, credenciamento e inventário de equipamentos. */
public final class NetworkService {
    private final Db db;
    private final Settings settings;
    private final Audit audit;
    private final FieldCipher cipher;

    public NetworkService(Db db, Settings settings, Audit audit, FieldCipher cipher) {
        this.db = db;
        this.settings = settings;
        this.audit = audit;
        this.cipher = cipher;
    }

    public Document listPartners(CurrentUser user, Accreditation.Status status, String q, String city, Page page) {
        Permission.NETWORK_VIEW.require(user);
        List<Bson> f = new ArrayList<>(List.of(eq("kind", "PARTNER")));
        if (status != null) f.add(eq("accreditation.status", status.name()));
        if (q != null) f.add(regex("name", Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE)));
        if (city != null) f.add(eq("city", city));
        Bson projection = new Document("name", 1).append("partnerType", 1).append("city", 1).append("state", 1)
                .append("accreditation.status", 1).append("accreditation.precheck.passed", 1)
                .append("availability", 1).append("createdAt", 1).append("demo", 1);
        Document result = page.query(db.organizations, and(f), ascending("name"), projection, d -> d);
        @SuppressWarnings("unchecked")
        List<Document> items = (List<Document>) result.get("items");
        Map<ObjectId, Integer> counts = printerCounts(items.stream().map(d -> d.getObjectId("_id")).toList());
        items.forEach(d -> d.append("printerCount", counts.getOrDefault(d.getObjectId("_id"), 0)));
        result.put("items", Json.api(items));
        return result;
    }

    public Document partner(CurrentUser user, ObjectId orgId) {
        Permission.NETWORK_VIEW.require(user);
        Document org = requirePartner(orgId);
        org.append("printers", db.printers.find(eq("organizationId", orgId)).sort(ascending("name")).into(new ArrayList<>()));
        org.append("team", db.users.find(eq("organizationId", orgId))
                .projection(new Document("name", 1).append("orgManager", 1).append("active", 1))
                .sort(ascending("name")).into(new ArrayList<>()));
        List<String> active = DemandStatus.WITH_PARTNER;
        org.append("activeJobs", db.demands.countDocuments(and(eq("assignedOrgId", orgId), in("status", active))));
        org.append("completedJobs", db.demands.countDocuments(and(eq("assignedOrgId", orgId), eq("status", "CONCLUIDA"))));
        org.append("allowedActions", allowedActions(user, org));
        org.append("precheckDisclaimer", Precheck.DISCLAIMER);
        return Contacts.open(cipher, org);
    }

    /** Recalcula a pré-verificação com a configuração atual (ex.: após mudar requisitos). */
    public Document recheck(CurrentUser user, ObjectId orgId) {
        Permission.ACCREDITATION_PENDENCY.require(user);
        Document org = requirePartner(orgId);
        Document stored = PartnerService.toDocument(PartnerService.computePrecheck(db, settings, org));
        db.organizations.updateOne(eq("_id", orgId), Updates.set("accreditation.precheck", stored));
        return partner(user, orgId);
    }

    public Document decide(CurrentUser user, ObjectId orgId, Accreditation.Action action, String justification) {
        if (action == Accreditation.Action.SUBMIT) throw ApiException.forbidden();
        Document org = requirePartner(orgId);
        if (justification == null) {
            throw ApiException.validation(Map.of("justification", "Informe a justificativa da decisão."));
        }
        boolean passed = PartnerService.computePrecheck(db, settings, org).passed();
        applyAccreditation(db, audit, user, org, action, justification, passed);
        return partner(user, orgId);
    }

    /** Aplica uma transição de credenciamento com atualização condicional e registro da decisão. */
    static Document applyAccreditation(Db db, Audit audit, CurrentUser user, Document org,
                                       Accreditation.Action action, String justification, boolean precheckPassed) {
        ObjectId orgId = org.getObjectId("_id");
        Accreditation.Status current = Accreditation.Status.valueOf(org.get("accreditation", Document.class).getString("status"));
        Accreditation.Status next = Accreditation.authorize(action, current, user, orgId, precheckPassed);
        Document decision = new Document("action", action.name()).append("label", action.label)
                .append("from", current.name()).append("to", next.name())
                .append("by", user.id()).append("byName", user.name()).append("at", new Date())
                .append("justification", justification).append("precheckPassed", precheckPassed);
        long changed = db.organizations.updateOne(and(eq("_id", orgId), eq("accreditation.status", current.name())),
                Updates.combine(Updates.set("accreditation.status", next.name()),
                        Updates.push("accreditation.decisions", decision), Updates.set("updatedAt", new Date())))
                .getModifiedCount();
        if (changed == 0) throw ApiException.conflict("O credenciamento foi alterado por outra pessoa. Recarregue a página.");
        audit.record(user, "ACCREDITATION_" + action.name(), "organization", orgId,
                new Document("from", current.name()).append("to", next.name()).append("justification", justification));
        return decision;
    }

    public Document inventory(CurrentUser user, String technology, String material, String status,
                              Accreditation.Status accreditation, String city, Page page) {
        Permission.NETWORK_VIEW.require(user);
        List<Bson> printerFilter = new ArrayList<>();
        if (technology != null) printerFilter.add(eq("technology", technology));
        if (material != null) printerFilter.add(eq("materials", material));
        if (status != null) printerFilter.add(eq("status", status));
        List<Bson> orgFilter = new ArrayList<>();
        if (accreditation != null) orgFilter.add(eq("org.accreditation.status", accreditation.name()));
        if (city != null) orgFilter.add(eq("org.city", city));
        List<Bson> pipeline = new ArrayList<>();
        if (!printerFilter.isEmpty()) pipeline.add(Aggregates.match(and(printerFilter)));
        pipeline.add(Aggregates.lookup("organizations", "organizationId", "_id", "org"));
        pipeline.add(Aggregates.unwind("$org"));
        if (!orgFilter.isEmpty()) pipeline.add(Aggregates.match(and(orgFilter)));
        pipeline.add(Aggregates.project(new Document("name", 1).append("model", 1).append("technology", 1)
                .append("materials", 1).append("buildVolume", 1).append("status", 1)
                .append("reserved", new Document("$ne", Arrays.asList("$reservedFor", null)))
                .append("organizationId", 1).append("organizationName", "$org.name").append("city", "$org.city")
                .append("accreditationStatus", "$org.accreditation.status")
                .append("accepting", "$org.availability.accepting").append("weeklyHours", "$org.availability.weeklyHours")
                .append("leadTimeDays", "$org.availability.leadTimeDays").append("demo", 1)));
        pipeline.add(Aggregates.sort(ascending("organizationName", "name")));
        pipeline.add(Aggregates.facet(
                new Facet("items", Aggregates.skip(page.skip()), Aggregates.limit(page.size())),
                new Facet("total", Aggregates.count("n"))));
        Document facet = db.printers.aggregate(pipeline).first();
        List<Document> items = facet.getList("items", Document.class);
        List<Document> totals = facet.getList("total", Document.class);
        long total = totals.isEmpty() ? 0 : totals.get(0).getInteger("n");
        Document summary = new Document("available", db.printers.countDocuments(and(eq("status", "DISPONIVEL"), eq("reservedFor", null))))
                .append("reserved", db.printers.countDocuments(ne("reservedFor", null)))
                .append("maintenance", db.printers.countDocuments(eq("status", "MANUTENCAO")));
        return page.result((List<?>) Json.api(items), total).append("summary", summary);
    }

    private List<Document> allowedActions(CurrentUser user, Document org) {
        Accreditation.Status current = Accreditation.Status.valueOf(org.get("accreditation", Document.class).getString("status"));
        List<Document> out = new ArrayList<>();
        for (Accreditation.Action a : Accreditation.Action.values()) {
            if (a.permission != null && a.permission.allows(user) && a.from.contains(current)) {
                out.add(new Document("action", a.name()).append("label", a.label));
            }
        }
        return out;
    }

    private Map<ObjectId, Integer> printerCounts(List<ObjectId> orgIds) {
        Map<ObjectId, Integer> counts = new HashMap<>();
        if (orgIds.isEmpty()) return counts;
        db.printers.aggregate(List.of(
                Aggregates.match(and(in("organizationId", orgIds), ne("status", "INATIVA"))),
                Aggregates.group("$organizationId", com.mongodb.client.model.Accumulators.sum("n", 1))
        )).forEach(d -> counts.put(d.getObjectId("_id"), d.getInteger("n")));
        return counts;
    }

    private Document requirePartner(ObjectId orgId) {
        Document org = db.organizations.find(and(eq("_id", orgId), eq("kind", "PARTNER"))).first();
        if (org == null) throw ApiException.notFound("Parceiro");
        return org;
    }
}
