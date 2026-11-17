package hub.demandas;

import hub.autenticacao.Perfil;
import hub.autenticacao.Permissao;
import hub.autenticacao.UsuarioAtual;
import hub.comum.ExcecaoApi;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.Date;
import java.util.List;

/** Projeções da demanda por perfil e entradas de histórico. */
public final class VisoesDemanda {
    private VisoesDemanda() {}

    /** Garante que o usuário pode ver a demanda; parceiro sem vínculo recebe 404 (não revela existência). */
    public static void requireVisible(UsuarioAtual user, Document demand) {
        if (Permissao.DEMAND_VIEW.allows(user)) return;
        if (user.has(Perfil.PARTNER) && partnerWasAssigned(demand, user.organizationId())) return;
        if (user.has(Perfil.PARTNER)) throw ExcecaoApi.notFound("Demanda");
        throw ExcecaoApi.forbidden();
    }

    public static boolean partnerWasAssigned(Document demand, ObjectId orgId) {
        return orgId != null && demand.getList("assignments", Document.class, List.of()).stream()
                .anyMatch(a -> orgId.equals(a.getObjectId("organizationId")));
    }

    public static boolean isCurrentPartner(Document demand, ObjectId orgId) {
        return orgId != null && orgId.equals(demand.getObjectId("assignedOrgId"));
    }

    public static Document lastAssignment(Document demand) {
        List<Document> list = demand.getList("assignments", Document.class, List.of());
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    public static Document labels(Document d) {
        StatusDemanda status = StatusDemanda.valueOf(d.getString("status"));
        Prioridade priority = Prioridade.valueOf(d.getString("priority"));
        return d.append("statusLabel", status.label).append("priorityLabel", priority.label);
    }

    public static List<Document> actions(Document d, UsuarioAtual user) {
        StatusDemanda status = StatusDemanda.valueOf(d.getString("status"));
        return MaquinaEstadosDemanda.allowedActions(status, user, d.getObjectId("assignedOrgId")).stream()
                .map(a -> new Document("action", a.name()).append("label", a.label)
                        .append("requiresJustification", a.requiresJustification)).toList();
    }

    /**
     * Visão do parceiro: só o necessário para produzir. Sem referência de paciente, notas internas,
     * responsável AACD nem atribuições de outras organizações.
     */
    public static Document forPartner(Document d, UsuarioAtual user) {
        ObjectId org = user.organizationId();
        boolean current = isCurrentPartner(d, org);
        Document protocol = d.get("protocol", Document.class);
        Document out = new Document("_id", d.getObjectId("_id")).append("code", d.getString("code"))
                .append("title", d.getString("title")).append("technicalDescription", d.getString("technicalDescription"))
                .append("quantity", d.getInteger("quantity")).append("priority", d.getString("priority"))
                .append("dueDate", d.getString("dueDate")).append("requirements", d.get("requirements"))
                .append("productionCycle", d.getInteger("productionCycle", 0))
                .append("demo", d.getBoolean("demo", false));
        labels(out.append("status", d.getString("status")));
        if (!current) {
            out.put("status", null);
            out.put("statusLabel", "Encerrado para sua organização");
        }
        Document assignment = d.getList("assignments", Document.class, List.of()).stream()
                .filter(a -> org.equals(a.getObjectId("organizationId"))).reduce((a, b) -> b).orElse(null);
        out.append("assignment", assignment == null ? null : new Document(assignment).append("recommendation", null));
        out.append("protocol", protocol == null || !current ? null : new Document("code", protocol.getString("code"))
                .append("title", protocol.getString("title")).append("version", protocol.getInteger("version"))
                .append("snapshot", protocol.get("snapshot")));
        out.append("files", current && assignment != null ? assignment.get("files") : List.of());
        out.append("evidence", d.getList("evidence", Document.class, List.of()).stream()
                .filter(e -> org.equals(e.getObjectId("organizationId"))).toList());
        out.append("productionReports", d.getList("productionReports", Document.class, List.of()).stream()
                .filter(r -> org.equals(r.getObjectId("organizationId"))).toList());
        out.append("inspections", d.getList("inspections", Document.class, List.of()).stream()
                .filter(i -> org.equals(i.getObjectId("organizationId"))).toList());
        out.append("occurrences", d.getList("occurrences", Document.class, List.of()).stream()
                .filter(o -> org.equals(o.getObjectId("organizationId"))).toList());
        out.append("history", d.getList("history", Document.class, List.of()).stream()
                .filter(h -> org.equals(h.getObjectId("organizationId")))
                .map(h -> new Document(h).append("data", partnerSafe(h.get("data", Document.class)))).toList());
        out.append("allowedActions", current ? actions(d, user) : List.of());
        return out;
    }

    private static Document partnerSafe(Document data) {
        if (data == null) return null;
        Document copy = new Document(data);
        copy.remove("recommendation");
        copy.remove("changes");
        return copy;
    }

    public static Document history(AcaoDemanda action, String label, StatusDemanda from, StatusDemanda to,
                                   UsuarioAtual user, String justification, ObjectId organizationId, Document data) {
        return new Document("at", new Date()).append("action", action == null ? label : action.name())
                .append("label", action == null ? label : action.label)
                .append("from", from == null ? null : from.name()).append("to", to == null ? null : to.name())
                .append("by", user.id()).append("byName", user.name())
                .append("byRoles", user.roles().stream().map(Enum::name).sorted().toList())
                .append("justification", justification).append("organizationId", organizationId)
                .append("data", data == null ? new Document() : data);
    }
}
