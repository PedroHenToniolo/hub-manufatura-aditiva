package hub.parceiros;

import hub.comum.Plural;
import hub.recomendacao.Recomendador.Volume;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Etapa 1 do protocolo de homologação: pré-verificação automática de completude e dos
 * requisitos técnicos configurados pela AACD. Requisito não configurado gera AVISO,
 * nunca um valor inventado. O resultado não substitui a decisão do responsável técnico.
 */
public final class PreVerificacao {
    private PreVerificacao() {}

    public static final String DISCLAIMER =
            "Esta conferência é automática e não é aprovação. Quem decide é o administrador ou o responsável técnico da AACD.";

    public enum Level { OK, AVISO, FALHA }

    public record Item(String rule, Level level, String message) {}

    public record Result(boolean passed, List<Item> items) {}

    public record OrgInfo(String name, String partnerType, String contactName, String contactEmail,
                          String city, String state, Integer weeklyHours, Integer leadTimeDays) {}

    public record PrinterInfo(String name, String technology, List<String> materials, Volume buildVolume, String status) {}

    public record Requirements(List<String> acceptedTechnologies, List<String> acceptedMaterials,
                               Volume minBuildVolume, int minPrinters) {}

    public static Result run(OrgInfo org, List<PrinterInfo> allPrinters, Requirements req) {
        List<PrinterInfo> printers = allPrinters.stream().filter(p -> !"INATIVA".equals(p.status())).toList();
        List<Item> items = new ArrayList<>();
        items.add(registration(org));
        items.add(availability(org));
        items.add(printerCount(printers, req.minPrinters()));
        items.add(printerCompleteness(printers));
        items.add(configured("Tecnologias aceitas", req.acceptedTechnologies().isEmpty(), printers,
                p -> req.acceptedTechnologies().contains(p.technology()),
                "tecnologia aceita (" + String.join(", ", req.acceptedTechnologies()) + ")"));
        items.add(configured("Materiais aceitos pela AACD", req.acceptedMaterials().isEmpty(), printers,
                p -> p.materials().stream().anyMatch(req.acceptedMaterials()::contains),
                "ao menos um material aceito (" + String.join(", ", req.acceptedMaterials()) + ")"));
        items.add(configured("Volume mínimo de impressão", req.minBuildVolume() == null, printers,
                p -> p.buildVolume() != null && p.buildVolume().fits(req.minBuildVolume()),
                "volume mínimo " + req.minBuildVolume()));
        boolean passed = items.stream().noneMatch(i -> i.level() == Level.FALHA);
        return new Result(passed, items);
    }

    private static Item registration(OrgInfo org) {
        List<String> missing = new ArrayList<>();
        if (blank(org.name())) missing.add("nome da organização");
        if (blank(org.partnerType())) missing.add("tipo de parceiro");
        if (blank(org.contactName())) missing.add("nome do responsável");
        if (blank(org.contactEmail())) missing.add("e-mail do responsável");
        if (blank(org.city()) || blank(org.state())) missing.add("município/UF");
        return missing.isEmpty()
                ? new Item("Dados cadastrais", Level.OK, "Dados cadastrais completos.")
                : new Item("Dados cadastrais", Level.FALHA, "Faltam: " + String.join(", ", missing) + ".");
    }

    private static Item availability(OrgInfo org) {
        return org.weeklyHours() != null && org.leadTimeDays() != null
                ? new Item("Disponibilidade", Level.OK, "Disponibilidade e prazo típico informados.")
                : new Item("Disponibilidade", Level.FALHA, "Informe horas semanais disponíveis e prazo típico de produção.");
    }

    private static Item printerCount(List<PrinterInfo> printers, int min) {
        return printers.size() >= min
                ? new Item("Equipamentos", Level.OK,
                        Plural.of(printers.size(), "impressora ativa cadastrada", "impressoras ativas cadastradas") + ".")
                : new Item("Equipamentos", Level.FALHA,
                        "Cadastre ao menos " + Plural.of(min, "impressora ativa", "impressoras ativas") + ".");
    }

    private static Item printerCompleteness(List<PrinterInfo> printers) {
        List<String> incomplete = printers.stream()
                .filter(p -> blank(p.technology()) || p.materials() == null || p.materials().isEmpty() || p.buildVolume() == null)
                .map(PrinterInfo::name).toList();
        return incomplete.isEmpty()
                ? new Item("Especificações", Level.OK, "Todas as impressoras têm tecnologia, materiais e volume informados.")
                : new Item("Especificações", Level.FALHA,
                        "Complete tecnologia, materiais e volume de: " + String.join(", ", incomplete) + ".");
    }

    private static Item configured(String rule, boolean notConfigured, List<PrinterInfo> printers,
                                   Predicate<PrinterInfo> meets, String expectation) {
        if (notConfigured) {
            return new Item(rule, Level.AVISO, "Requisito não configurado pela AACD. Este item será analisado manualmente.");
        }
        List<String> failing = printers.stream().filter(meets.negate()).map(PrinterInfo::name).toList();
        if (failing.size() == printers.size()) {
            return new Item(rule, Level.FALHA, "Nenhuma impressora atende: " + expectation + ".");
        }
        if (!failing.isEmpty()) {
            return new Item(rule, Level.AVISO, "Não atendem (" + expectation + "): " + String.join(", ", failing) + ".");
        }
        return new Item(rule, Level.OK, "Todas as impressoras atendem: " + expectation + ".");
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
