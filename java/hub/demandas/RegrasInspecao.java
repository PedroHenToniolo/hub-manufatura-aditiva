package hub.demandas;

import java.util.ArrayList;
import java.util.List;

/** Etapa 3 do protocolo: o que impede registrar uma inspeção como aprovada (documentacao/ESPECIFICACAO.md §3.5). */
public final class RegrasInspecao {
    private RegrasInspecao() {}

    public enum Result { CONFORME, NAO_CONFORME, NAO_AVALIADO }

    public record CheckItem(String item, String observed, Result result) {}

    /**
     * @param requiredItems parâmetros do protocolo congelado que precisam constar no checklist
     * @return motivos que bloqueiam a aprovação (vazio = pode aprovar)
     */
    public static List<String> approvalBlockers(List<String> requiredItems, List<CheckItem> checklist, int evidenceCount) {
        List<String> blockers = new ArrayList<>();
        if (checklist.isEmpty()) blockers.add("O checklist de inspeção está vazio.");
        for (String required : requiredItems) {
            if (checklist.stream().noneMatch(c -> c.item().equals(required))) {
                blockers.add("Validação obrigatória ausente no checklist: " + required + ".");
            }
        }
        for (CheckItem c : checklist) {
            if (c.result() != Result.CONFORME) {
                blockers.add("Item \"" + c.item() + "\" está " + (c.result() == Result.NAO_AVALIADO ? "pendente de avaliação" : "não conforme") + ".");
            }
        }
        if (evidenceCount < 1) blockers.add("Anexe ao menos uma evidência (foto, relatório ou medição).");
        return blockers;
    }
}
