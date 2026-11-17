package hub.recomendacao;

import hub.comum.Plural;
import org.bson.types.ObjectId;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Recomendação determinística por regras (ADR-006): primeiro filtros obrigatórios,
 * depois soma ponderada de critérios normalizados entre 0 e 1. Não é IA.
 */
public final class Recomendador {
    private Recomendador() {}

    public record Volume(int x, int y, int z) {
        /** Cabe se as dimensões ordenadas couberem, já que a peça pode ser rotacionada. */
        public boolean fits(Volume required) {
            int[] mine = sorted(), need = required.sorted();
            for (int i = 0; i < 3; i++) if (mine[i] < need[i]) return false;
            return true;
        }

        int[] sorted() {
            int[] v = {x, y, z};
            Arrays.sort(v);
            return v;
        }

        @Override public String toString() { return "X " + x + " mm, Y " + y + " mm, Z " + z + " mm"; }
    }

    public record GeoPoint(double lat, double lng) {}

    public record Weights(int availability, int deadline, int proximity, int load) {
        int total() { return availability + deadline + proximity + load; }
    }

    public record Criteria(String technology, List<String> materials, Volume minVolume,
                           LocalDate dueDate, LocalDate today) {}

    public record Candidate(ObjectId orgId, String orgName, String accreditationStatus, boolean accepting,
                            Integer weeklyHours, Integer leadTimeDays, Double lat, Double lng, String city,
                            int activeJobs, ObjectId printerId, String printerName, String printerStatus,
                            boolean reserved, String technology, List<String> materials, Volume buildVolume) {}

    public record CriterionScore(String criterion, String label, int weight, double value, String explanation) {}

    public record Ranked(Candidate candidate, double score, Double distanceKm,
                         List<String> mandatory, List<CriterionScore> breakdown) {}

    public record Excluded(Candidate candidate, List<String> reasons) {}

    public record MatchResult(List<Ranked> ranked, List<Excluded> excluded) {}

    public static MatchResult match(Criteria criteria, List<Candidate> candidates, Weights weights,
                                    GeoPoint deliveryPoint, double proximityRadiusKm) {
        List<Ranked> ranked = new ArrayList<>();
        List<Excluded> excluded = new ArrayList<>();
        for (Candidate c : candidates) {
            List<String> failures = mandatoryFailures(criteria, c);
            if (failures.isEmpty()) {
                ranked.add(rank(criteria, c, weights, deliveryPoint, proximityRadiusKm));
            } else {
                excluded.add(new Excluded(c, failures));
            }
        }
        ranked.sort(Comparator.comparingDouble(Ranked::score).reversed()
                .thenComparing(r -> r.distanceKm() == null ? Double.MAX_VALUE : r.distanceKm())
                .thenComparing(r -> r.candidate().orgName())
                .thenComparing(r -> r.candidate().printerId()));
        excluded.sort(Comparator.comparing((Excluded e) -> e.candidate().orgName())
                .thenComparing(e -> e.candidate().printerId()));
        return new MatchResult(ranked, excluded);
    }

    static List<String> mandatoryFailures(Criteria criteria, Candidate c) {
        List<String> reasons = new ArrayList<>();
        if (!"APROVADO".equals(c.accreditationStatus())) {
            reasons.add("Credenciamento não vigente (situação: " + c.accreditationStatus() + ").");
        }
        if (!c.accepting()) reasons.add("Organização não está aceitando novos trabalhos.");
        if (!"DISPONIVEL".equals(c.printerStatus())) reasons.add("Impressora indisponível (" + c.printerStatus() + ").");
        if (c.reserved()) reasons.add("Impressora já reservada para outra demanda.");
        if (criteria.technology() != null && !criteria.technology().equals(c.technology())) {
            reasons.add("Tecnologia " + c.technology() + " diferente da exigida (" + criteria.technology() + ").");
        }
        List<String> missing = criteria.materials().stream().filter(m -> !c.materials().contains(m)).toList();
        if (!missing.isEmpty()) reasons.add("Não suporta material exigido: " + String.join(", ", missing) + ".");
        if (criteria.minVolume() != null && (c.buildVolume() == null || !c.buildVolume().fits(criteria.minVolume()))) {
            reasons.add("Volume de impressão " + (c.buildVolume() == null ? "não informado" : c.buildVolume())
                    + " menor que o mínimo exigido (" + criteria.minVolume() + ").");
        }
        return reasons;
    }

    private static Ranked rank(Criteria criteria, Candidate c, Weights w, GeoPoint point, double radiusKm) {
        Double distance = c.lat() == null || c.lng() == null ? null
                : haversineKm(point.lat(), point.lng(), c.lat(), c.lng());
        List<CriterionScore> breakdown = List.of(
                availability(c, w.availability()),
                deadline(criteria, c, w.deadline()),
                proximity(distance, radiusKm, w.proximity()),
                load(c, w.load()));
        double weighted = breakdown.stream().mapToDouble(s -> s.weight() * s.value()).sum();
        double score = w.total() == 0 ? 0 : Math.round(weighted / w.total() * 1000) / 10.0;
        return new Ranked(c, score, distance == null ? null : Math.round(distance * 10) / 10.0,
                mandatoryPassed(criteria), breakdown);
    }

    private static List<String> mandatoryPassed(Criteria criteria) {
        List<String> passed = new ArrayList<>(List.of(
                "Credenciamento vigente",
                "Organização aceitando trabalhos",
                "Impressora disponível e sem reserva"));
        if (criteria.technology() != null) passed.add("Tecnologia " + criteria.technology());
        if (!criteria.materials().isEmpty()) passed.add("Materiais: " + String.join(", ", criteria.materials()));
        if (criteria.minVolume() != null) passed.add("Volume mínimo " + criteria.minVolume());
        return passed;
    }

    private static CriterionScore availability(Candidate c, int weight) {
        if (c.weeklyHours() == null) {
            return new CriterionScore("availability", "Disponibilidade", weight, 0.5,
                    "Disponibilidade semanal não informada (pontuação neutra).");
        }
        double value = Math.min(c.weeklyHours() / 40.0, 1.0);
        return new CriterionScore("availability", "Disponibilidade", weight, round(value),
                "Declara " + c.weeklyHours() + " h/semana disponíveis (40 h ou mais = pontuação máxima).");
    }

    private static CriterionScore deadline(Criteria criteria, Candidate c, int weight) {
        if (criteria.dueDate() == null) {
            return new CriterionScore("deadline", "Prazo", weight, 0.5, "Demanda sem prazo definido (pontuação neutra).");
        }
        if (c.leadTimeDays() == null) {
            return new CriterionScore("deadline", "Prazo", weight, 0.5, "Prazo típico do parceiro não informado (pontuação neutra).");
        }
        long days = ChronoUnit.DAYS.between(criteria.today(), criteria.dueDate());
        int lead = c.leadTimeDays();
        if (lead <= days) {
            return new CriterionScore("deadline", "Prazo", weight, 1.0,
                    "Prazo típico de " + Plural.of(lead, "dia", "dias") + " cabe no tempo restante ("
                            + Plural.of(days, "dia", "dias") + ").");
        }
        double value = days <= 0 ? 0 : round((double) days / lead);
        return new CriterionScore("deadline", "Prazo", weight, value,
                "Prazo típico de " + Plural.of(lead, "dia", "dias") + " excede o tempo restante ("
                        + Plural.of(Math.max(days, 0), "dia", "dias") + ").");
    }

    private static CriterionScore proximity(Double distance, double radiusKm, int weight) {
        if (distance == null) {
            return new CriterionScore("proximity", "Proximidade", weight, 0.5,
                    "Localização não informada (pontuação neutra).");
        }
        double value = Math.max(0, 1 - distance / radiusKm);
        return new CriterionScore("proximity", "Proximidade", weight, round(value),
                String.format(Locale.ROOT, "Cerca de %.1f km do ponto de entrega (raio de referência: %.0f km).",
                        distance, radiusKm));
    }

    private static CriterionScore load(Candidate c, int weight) {
        double value = 1.0 / (1 + c.activeJobs());
        return new CriterionScore("load", "Carga atual", weight, round(value),
                Plural.of(c.activeJobs(), "trabalho ativo", "trabalhos ativos") + " na organização.");
    }

    static double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1), dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static double round(double v) { return Math.round(v * 1000) / 1000.0; }
}
