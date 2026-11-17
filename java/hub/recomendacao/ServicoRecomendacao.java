package hub.recomendacao;

import com.mongodb.client.model.Accumulators;
import com.mongodb.client.model.Aggregates;
import hub.administracao.Parametros;
import hub.banco.BancoDados;
import hub.demandas.RegrasDemanda;
import hub.demandas.StatusDemanda;
import hub.recomendacao.Recomendador.*;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

import static com.mongodb.client.model.Filters.*;

/** Monta os candidatos a partir do banco e aplica o {@link Recomendador}. */
public final class ServicoRecomendacao {
    public static final ZoneId ZONE = hub.comum.Tempo.ZONE;
    public static final String NOTE = "Recomendação por regras fixas e configuráveis. Não é inteligência artificial. "
            + "A atribuição é decisão da equipe AACD e só vale após o aceite do parceiro.";

    private final BancoDados db;
    private final Parametros settings;

    public ServicoRecomendacao(BancoDados db, Parametros settings) {
        this.db = db;
        this.settings = settings;
    }

    public MatchResult match(Document demand) {
        return Recomendador.match(criteria(demand), candidates(), settings.weights(), settings.deliveryPoint(),
                settings.proximityRadiusKm());
    }

    public static Criteria criteria(Document demand) {
        Document protocol = demand.get("protocol", Document.class);
        Document snapshot = protocol == null ? null : protocol.get("snapshot", Document.class);
        Document req = RegrasDemanda.effectiveRequirements(demand.get("requirements", Document.class),
                snapshot == null ? null : snapshot.get("requirements", Document.class));
        String due = demand.getString("dueDate");
        return new Criteria(req.getString("technology"), req.getList("materials", String.class, List.of()),
                Parametros.toVolume(req.get("minVolume")), due == null ? null : LocalDate.parse(due), LocalDate.now(ZONE));
    }

    public Document toApi(MatchResult r, Document demand) {
        Criteria c = criteria(demand);
        List<Document> ranked = new ArrayList<>();
        for (int i = 0; i < r.ranked().size(); i++) ranked.add(ranked(r.ranked().get(i), i + 1));
        List<Document> excluded = r.excluded().stream().limit(50)
                .map(e -> candidate(e.candidate()).append("reasons", e.reasons())).toList();
        Document dp = settings.get().get("matching", Document.class).get("deliveryPoint", Document.class);
        return new Document("note", NOTE)
                .append("criteria", new Document("technology", c.technology()).append("materials", c.materials())
                        .append("minVolume", c.minVolume() == null ? null : c.minVolume().toString())
                        .append("dueDate", demand.getString("dueDate")))
                .append("weights", settings.get().get("matching", Document.class).get("weights"))
                .append("deliveryPoint", dp.getString("label"))
                .append("ranked", ranked).append("excluded", excluded).append("excludedTotal", r.excluded().size())
                .append("generatedAt", new Date());
    }

    public static Document ranked(Ranked r, int position) {
        return candidate(r.candidate()).append("position", position).append("score", r.score())
                .append("distanceKm", r.distanceKm()).append("mandatory", r.mandatory())
                .append("breakdown", r.breakdown().stream().map(b -> new Document("criterion", b.criterion())
                        .append("label", b.label()).append("weight", b.weight()).append("value", b.value())
                        .append("explanation", b.explanation())).toList());
    }

    private static Document candidate(Candidate c) {
        return new Document("organizationId", c.orgId()).append("organizationName", c.orgName()).append("city", c.city())
                .append("printerId", c.printerId()).append("printerName", c.printerName())
                .append("technology", c.technology()).append("materials", c.materials())
                .append("buildVolume", c.buildVolume() == null ? null : c.buildVolume().toString())
                .append("activeJobs", c.activeJobs());
    }

    List<Candidate> candidates() {
        Map<ObjectId, Document> orgs = new HashMap<>();
        db.organizations.find(eq("kind", "PARTNER")).forEach(o -> orgs.put(o.getObjectId("_id"), o));
        Map<ObjectId, Integer> load = activeJobsByOrg();
        List<Candidate> out = new ArrayList<>();
        db.printers.find(in("organizationId", orgs.keySet())).forEach(p -> {
            Document org = orgs.get(p.getObjectId("organizationId"));
            Document availability = org.get("availability", new Document());
            Document location = org.get("location", Document.class);
            out.add(new Candidate(org.getObjectId("_id"), org.getString("name"),
                    org.get("accreditation", Document.class).getString("status"),
                    availability.getBoolean("accepting", false), availability.getInteger("weeklyHours"),
                    availability.getInteger("leadTimeDays"),
                    location == null ? null : location.getDouble("lat"), location == null ? null : location.getDouble("lng"),
                    org.getString("city"), load.getOrDefault(org.getObjectId("_id"), 0),
                    p.getObjectId("_id"), p.getString("name"), p.getString("status"), p.get("reservedFor") != null,
                    p.getString("technology"), p.getList("materials", String.class, List.of()),
                    Parametros.toVolume(p.get("buildVolume"))));
        });
        return out;
    }

    private Map<ObjectId, Integer> activeJobsByOrg() {
        List<String> active = StatusDemanda.WITH_PARTNER;
        Map<ObjectId, Integer> load = new HashMap<>();
        db.demands.aggregate(List.of(
                Aggregates.match(and(in("status", active), ne("assignedOrgId", null))),
                Aggregates.group("$assignedOrgId", Accumulators.sum("n", 1))))
                .forEach(d -> load.put(d.getObjectId("_id"), d.getInteger("n")));
        return load;
    }
}
