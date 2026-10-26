package hub.reports;

import com.mongodb.client.model.Accumulators;
import com.mongodb.client.model.Aggregates;
import hub.auth.CurrentUser;
import hub.auth.Permission;
import hub.auth.Role;
import hub.common.ApiException;
import hub.common.Db;
import hub.demands.DemandStatus;
import hub.demands.DemandViews;
import hub.demands.Priority;
import hub.matching.MatchingService;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Sorts.descending;

/** PainÃ©is e relatÃ³rios operacionais (somente dados agregados, sem referÃªncia de paciente). */
public final class ReportService {
    private static final List<String> CLOSED = List.of("CONCLUIDA", "CANCELADA", "ENTREGA_REGISTRADA");
    private final Db db;

    public ReportService(Db db) { this.db = db; }

    public Document aacdDashboard(CurrentUser user) {
        Permission.DASHBOARD_AACD.require(user);
        String today = LocalDate.now(MatchingService.ZONE).toString();
        String week = LocalDate.now(MatchingService.ZONE).plusDays(7).toString();
        Map<String, Object> byStatus = new LinkedHashMap<>();
        Map<String, Integer> counts = countBy(db.demands, null, "$status");
        for (DemandStatus s : DemandStatus.values()) {
            byStatus.put(s.name(), new Document("label", s.label).append("count", counts.getOrDefault(s.name(), 0)));
        }
        Map<String, Integer> priorityCounts = countBy(db.demands, nin("status", CLOSED), "$priority");
        Map<String, Object> byPriority = new LinkedHashMap<>();
        for (Priority p : Priority.values()) {
            byPriority.put(p.name(), new Document("label", p.label).append("count", priorityCounts.getOrDefault(p.name(), 0)));
        }
        Bson open = nin("status", CLOSED);
        Document projection = new Document("code", 1).append("title", 1).append("status", 1).append("priority", 1)
                .append("dueDate", 1).append("assignedOrgName", 1);
        return new Document("byStatus", byStatus).append("byPriority", byPriority)
                .append("overdue", db.demands.countDocuments(and(open, lt("dueDate", today))))
                .append("dueSoon", db.demands.find(and(open, gte("dueDate", today), lte("dueDate", week)))
                        .projection(projection).sort(ascending("dueDate")).limit(8).map(DemandViews::labels).into(new ArrayList<>()))
                .append("urgent", db.demands.find(and(open, eq("priority", "URGENTE")))
                        .projection(projection).sort(ascending("dueDate")).limit(8).map(DemandViews::labels).into(new ArrayList<>()))
                .append("capacity", new Document("approvedPartners", db.organizations.countDocuments(
                                and(eq("kind", "PARTNER"), eq("accreditation.status", "APROVADO"))))
                        .append("acceptingPartners", db.organizations.countDocuments(and(eq("kind", "PARTNER"),
                                eq("accreditation.status", "APROVADO"), eq("availability.accepting", true))))
                        .append("printersAvailable", db.printers.countDocuments(and(eq("status", "DISPONIVEL"), eq("reservedFor", null))))
                        .append("printersReserved", db.printers.countDocuments(ne("reservedFor", null)))
                        .append("printersMaintenance", db.printers.countDocuments(eq("status", "MANUTENCAO"))))
                .append("pending", new Document("accreditationsToReview", db.organizations.countDocuments(
                                and(eq("kind", "PARTNER"), eq("accreditation.status", "EM_ANALISE"))))
                        .append("filesToHomologate", db.demands.countDocuments(and(in("status", List.of("RASCUNHO", "ABERTA")),
                                elemMatch("files", eq("status", "PENDENTE")))))
                        .append("awaitingInspection", db.demands.countDocuments(eq("status", "AGUARDANDO_INSPECAO")))
                        .append("awaitingAcceptance", db.demands.countDocuments(eq("status", "AGUARDANDO_ACEITE")))
                        .append("openUnassigned", db.demands.countDocuments(eq("status", "ABERTA")))
                        .append("readyToComplete", db.demands.countDocuments(eq("status", "ENTREGA_REGISTRADA"))));
    }

    public Document partnerDashboard(CurrentUser user) {
        if (!user.has(Role.PARTNER) || user.organizationId() == null) throw ApiException.forbidden();
        ObjectId org = user.organizationId();
        Document organization = db.organizations.find(eq("_id", org))
                .projection(new Document("name", 1).append("accreditation", 1).append("availability", 1)).first();
        if (organization == null) throw ApiException.forbidden();
        Document accreditation = organization.get("accreditation", Document.class);
        List<Document> decisions = accreditation.getList("decisions", Document.class, List.of());
        Map<String, Integer> jobs = countBy(db.demands, eq("assignedOrgId", org), "$status");
        return new Document("organization", new Document("name", organization.getString("name"))
                .append("availability", organization.get("availability")))
                .append("accreditation", new Document("status", accreditation.getString("status"))
                        .append("precheck", accreditation.get("precheck"))
                        .append("lastDecision", decisions.isEmpty() ? null : decisions.get(decisions.size() - 1)))
                .append("jobs", new Document("requests", jobs.getOrDefault("AGUARDANDO_ACEITE", 0))
                        .append("assigned", jobs.getOrDefault("ATRIBUIDA", 0))
                        .append("inProduction", jobs.getOrDefault("EM_PRODUCAO", 0))
                        .append("rework", jobs.getOrDefault("RETRABALHO", 0))
                        .append("awaitingInspection", jobs.getOrDefault("AGUARDANDO_INSPECAO", 0))
                        .append("completed", db.demands.countDocuments(and(eq("assignedOrgId", org),
                                in("status", List.of("APROVADA", "ENTREGA_REGISTRADA", "CONCLUIDA"))))))
                .append("printers", new Document("total", db.printers.countDocuments(eq("organizationId", org)))
                        .append("reserved", db.printers.countDocuments(and(eq("organizationId", org), ne("reservedFor", null)))));
    }

    public Document operational(CurrentUser user, LocalDate from, LocalDate to) {
        Permission.REPORTS_VIEW.require(user);
        LocalDate start = from == null ? LocalDate.now(MatchingService.ZONE).minusMonths(6).withDayOfMonth(1) : from;
        LocalDate end = to == null ? LocalDate.now(MatchingService.ZONE) : to;
        if (end.isBefore(start)) throw ApiException.badRequest("A data final deve ser posterior Ã  inicial.");
        Date startAt = Date.from(start.atStartOfDay().toInstant(ZoneOffset.UTC));
        Date endAt = Date.from(end.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));

        List<Document> created = monthly("createdAt", startAt, endAt);
        List<Document> completed = monthly("completedAt", startAt, endAt);
        List<Document> completedDocs = db.demands.find(and(gte("completedAt", startAt), lt("completedAt", endAt)))
                .projection(new Document("dueDate", 1).append("completedAt", 1).append("openedAt", 1)).into(new ArrayList<>());
        long onTime = completedDocs.stream().filter(d -> d.getString("dueDate") != null && !d.getDate("completedAt").toInstant()
                .atZone(MatchingService.ZONE).toLocalDate().isAfter(LocalDate.parse(d.getString("dueDate")))).count();
        double avgDays = completedDocs.stream().filter(d -> d.getDate("openedAt") != null)
                .mapToDouble(d -> (d.getDate("completedAt").getTime() - d.getDate("openedAt").getTime()) / 86_400_000.0)
                .average().orElse(0);

        Map<String, Integer> inspections = new LinkedHashMap<>();
        db.demands.aggregate(List.of(Aggregates.unwind("$inspections"),
                Aggregates.match(and(gte("inspections.at", startAt), lt("inspections.at", endAt))),
                Aggregates.group("$inspections.result", Accumulators.sum("n", 1))))
                .forEach(d -> inspections.put(d.getString("_id"), d.getInteger("n")));

        List<Document> byPartner = db.demands.aggregate(List.of(Aggregates.unwind("$inspections"),
                Aggregates.match(and(gte("inspections.at", startAt), lt("inspections.at", endAt))),
                Aggregates.group("$inspections.organizationId",
                        Accumulators.sum("approved", new Document("$cond", List.of(new Document("$eq", List.of("$inspections.result", "APROVADA")), 1, 0))),
                        Accumulators.sum("rework", new Document("$cond", List.of(new Document("$eq", List.of("$inspections.result", "RETRABALHO")), 1, 0))),
                        Accumulators.sum("rejected", new Document("$cond", List.of(new Document("$eq", List.of("$inspections.result", "REPROVADA")), 1, 0)))),
                Aggregates.lookup("organizations", "_id", "_id", "org"),
                Aggregates.project(new Document("approved", 1).append("rework", 1).append("rejected", 1)
                        .append("organizationName", new Document("$first", "$org.name"))),
                Aggregates.sort(descending("approved")))).into(new ArrayList<>());

        long refusals = db.demands.aggregate(List.of(Aggregates.unwind("$assignments"),
                Aggregates.match(and(eq("assignments.endReason", "RECUSADA"), gte("assignments.endedAt", startAt), lt("assignments.endedAt", endAt))),
                Aggregates.count("n"))).into(new ArrayList<>()).stream().findFirst().map(d -> d.getInteger("n").longValue()).orElse(0L);

        return new Document("period", new Document("from", start.toString()).append("to", end.toString()))
                .append("createdByMonth", created).append("completedByMonth", completed)
                .append("production", new Document("completed", completedDocs.size()).append("onTime", onTime)
                        .append("late", completedDocs.size() - onTime)
                        .append("averageCycleDays", Math.round(avgDays * 10) / 10.0).append("refusals", refusals))
                .append("inspections", new Document("APROVADA", inspections.getOrDefault("APROVADA", 0))
                        .append("RETRABALHO", inspections.getOrDefault("RETRABALHO", 0))
                        .append("REPROVADA", inspections.getOrDefault("REPROVADA", 0)))
                .append("byPartner", byPartner)
                .append("currentByStatus", countBy(db.demands, null, "$status"));
    }

    /** NÃºmeros pÃºblicos da rede â€” sem nenhuma informaÃ§Ã£o clÃ­nica. */
    public Document publicOverview() {
        Bson approved = and(eq("kind", "PARTNER"), eq("accreditation.status", "APROVADO"));
        List<String> cities = db.organizations.distinct("city", approved, String.class).into(new ArrayList<>());
        cities.sort(String::compareTo);
        return new Document("approvedPartners", db.organizations.countDocuments(approved))
                .append("municipalities", cities)
                .append("printers", db.printers.countDocuments(ne("status", "INATIVA")))
                .append("completedDemands", db.demands.countDocuments(eq("status", "CONCLUIDA")));
    }

    private List<Document> monthly(String field, Date start, Date end) {
        return db.demands.aggregate(List.of(
                Aggregates.match(and(gte(field, start), lt(field, end))),
                Aggregates.group(new Document("$dateToString", new Document("format", "%Y-%m").append("date", "$" + field)
                        .append("timezone", "America/Sao_Paulo")), Accumulators.sum("count", 1)),
                Aggregates.sort(ascending("_id")),
                Aggregates.project(new Document("_id", 0).append("month", "$_id").append("count", 1))))
                .into(new ArrayList<>());
    }

    private static Map<String, Integer> countBy(com.mongodb.client.MongoCollection<Document> collection, Bson filter, String field) {
        List<Bson> pipeline = new ArrayList<>();
        if (filter != null) pipeline.add(Aggregates.match(filter));
        pipeline.add(Aggregates.group(field, Accumulators.sum("n", 1)));
        Map<String, Integer> out = new LinkedHashMap<>();
        collection.aggregate(pipeline).forEach(d -> out.put(String.valueOf(d.get("_id")), d.getInteger("n")));
        return out;
    }

    static List<String> statuses() { return Arrays.stream(DemandStatus.values()).map(Enum::name).toList(); }
}
