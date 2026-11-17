package hub.demandas;

import org.bson.Document;

import java.util.ArrayList;
import java.util.List;

/** Pré-requisitos de transições que dependem do conteúdo da demanda (documentacao/ESPECIFICACAO.md §3.3). */
public final class RegrasDemanda {
    private RegrasDemanda() {}

    public static List<Document> currentFiles(Document demand) {
        return demand.getList("files", Document.class, List.of()).stream()
                .filter(f -> !"SUBSTITUIDO".equals(f.getString("status"))).toList();
    }

    /** Arquivos vigentes: ao menos um, todos homologados. */
    public static List<String> fileBlockers(Document demand) {
        List<String> blockers = new ArrayList<>();
        List<Document> current = currentFiles(demand);
        if (current.isEmpty()) blockers.add("Envie ao menos um arquivo de fabricação.");
        for (Document f : current) {
            if (!"HOMOLOGADO".equals(f.getString("status"))) {
                blockers.add("Arquivo \"" + f.getString("name") + "\" (v" + f.getInteger("version") + ") aguarda homologação do responsável técnico.");
            }
        }
        return blockers;
    }

    /** @param protocolVersion versão selecionada do protocolo (null se não encontrada) */
    public static List<String> openBlockers(Document demand, Document protocolVersion) {
        List<String> blockers = new ArrayList<>();
        if (isBlank(demand.getString("title")) || isBlank(demand.getString("technicalDescription"))) {
            blockers.add("Informe título e descrição técnica.");
        }
        if (demand.getInteger("quantity") == null) blockers.add("Informe a quantidade.");
        if (isBlank(demand.getString("dueDate"))) blockers.add("Informe o prazo.");
        if (demand.get("protocol") == null) {
            blockers.add("Selecione o protocolo técnico.");
        } else if (protocolVersion == null) {
            blockers.add("A versão do protocolo selecionada não existe.");
        } else if (!"HOMOLOGADA".equals(protocolVersion.getString("status"))) {
            blockers.add("A versão do protocolo selecionada não está homologada (situação: " + protocolVersion.getString("status") + ").");
        }
        blockers.addAll(fileBlockers(demand));
        return blockers;
    }

    /**
     * Requisitos usados na correspondência: o protocolo é o piso. A demanda só acrescenta o que o
     * protocolo não define (tecnologia, volume) e materiais adicionais; nunca remove exigência do protocolo.
     */
    public static Document effectiveRequirements(Document demand, Document protocol) {
        Document d = demand == null ? new Document() : demand;
        Document p = protocol == null ? new Document() : protocol;
        List<String> materials = new ArrayList<>(p.getList("materials", String.class, List.of()));
        for (String m : d.getList("materials", String.class, List.of())) if (!materials.contains(m)) materials.add(m);
        return new Document("technology", p.getString("technology") != null ? p.getString("technology") : d.getString("technology"))
                .append("materials", materials)
                .append("minVolume", p.get("minVolume") != null ? p.get("minVolume") : d.get("minVolume"));
    }

    public static List<String> completeBlockers(Document demand) {
        List<String> blockers = new ArrayList<>();
        int cycle = demand.getInteger("productionCycle", 0);
        List<Document> inspections = demand.getList("inspections", Document.class, List.of()).stream()
                .filter(i -> i.getInteger("cycle", -1) == cycle).toList();
        boolean approved = !inspections.isEmpty() && "APROVADA".equals(inspections.get(inspections.size() - 1).getString("result"));
        if (!approved) blockers.add("Não há inspeção aprovada para o ciclo de produção atual. A validação obrigatória está pendente.");
        if (demand.get("delivery") == null) blockers.add("Registre a entrega antes de concluir.");
        return blockers;
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
}
