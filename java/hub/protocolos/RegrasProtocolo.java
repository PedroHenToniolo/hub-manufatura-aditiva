package hub.protocolos;

import org.bson.Document;

import java.util.ArrayList;
import java.util.List;

/** Etapa 2 do protocolo: versão só é homologada com todos os parâmetros definidos pelo responsável. */
public final class RegrasProtocolo {
    private RegrasProtocolo() {}

    public static String statusOf(String value) {
        return value == null || value.isBlank() ? "PENDENTE" : "DEFINIDO";
    }

    public static List<String> homologationBlockers(List<Document> parameters) {
        List<String> blockers = new ArrayList<>();
        if (parameters.isEmpty()) blockers.add("Defina ao menos um parâmetro técnico antes de homologar.");
        for (Document p : parameters) {
            if (!"DEFINIDO".equals(statusOf(p.getString("value")))) {
                blockers.add("Parâmetro \"" + p.getString("name") + "\" está pendente de definição.");
            }
        }
        return blockers;
    }
}
