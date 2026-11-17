package hub.recomendacao;

import hub.recomendacao.Recomendador.*;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RecomendadorTeste {

    static final LocalDate TODAY = LocalDate.of(2026, 10, 26);
    static final GeoPoint AACD = new GeoPoint(-23.5935, -46.6566);
    static final Weights WEIGHTS = new Weights(30, 30, 25, 15);
    static final Criteria FDM_PETG = new Criteria("FDM", List.of("PETG"), new Volume(150, 100, 80), TODAY.plusDays(20), TODAY);

    static Candidate candidate(String name) {
        return new Candidate(new ObjectId(), name, "APROVADO", true, 20, 7, -23.66, -46.46, "Mauá", 0,
                new ObjectId(), name + ", impressora 1", "DISPONIVEL", false, "FDM",
                List.of("PLA", "PETG"), new Volume(220, 220, 250));
    }

    static Candidate with(Candidate c, java.util.function.UnaryOperator<CandidateBuilder> change) {
        return change.apply(new CandidateBuilder(c)).build();
    }

    @Test
    void compatibleCandidateIsRankedWithExplanation() {
        MatchResult r = Recomendador.match(FDM_PETG, List.of(candidate("FabLab A")), WEIGHTS, AACD, 60);
        assertEquals(1, r.ranked().size());
        Ranked top = r.ranked().get(0);
        assertTrue(top.score() > 0 && top.score() <= 100);
        assertEquals(4, top.breakdown().size());
        assertTrue(top.mandatory().stream().anyMatch(s -> s.contains("Credenciamento vigente")));
    }

    @Test
    void notAccreditedIsExcludedWithReason() {
        Candidate c = with(candidate("Pendente"), b -> b.accreditation("EM_ANALISE"));
        MatchResult r = Recomendador.match(FDM_PETG, List.of(c), WEIGHTS, AACD, 60);
        assertTrue(r.ranked().isEmpty());
        assertTrue(r.excluded().get(0).reasons().get(0).contains("Credenciamento não vigente"));
    }

    @Test
    void missingMaterialExcludes() {
        Candidate c = with(candidate("Só PLA"), b -> b.materials(List.of("PLA")));
        MatchResult r = Recomendador.match(FDM_PETG, List.of(c), WEIGHTS, AACD, 60);
        assertTrue(r.ranked().isEmpty());
        assertTrue(r.excluded().get(0).reasons().stream().anyMatch(s -> s.contains("PETG")));
    }

    @Test
    void wrongTechnologyExcludes() {
        Candidate c = with(candidate("Resina"), b -> b.technology("SLA"));
        assertTrue(Recomendador.match(FDM_PETG, List.of(c), WEIGHTS, AACD, 60).ranked().isEmpty());
    }

    @Test
    void tooSmallBuildVolumeExcludesButRotationIsAllowed() {
        Candidate small = with(candidate("Pequena"), b -> b.volume(new Volume(120, 120, 120)));
        Candidate rotated = with(candidate("Rotacionada"), b -> b.volume(new Volume(80, 160, 100)));
        MatchResult r = Recomendador.match(FDM_PETG, List.of(small, rotated), WEIGHTS, AACD, 60);
        assertEquals(List.of("Rotacionada"), r.ranked().stream().map(x -> x.candidate().orgName()).toList());
    }

    @Test
    void reservedOrUnavailablePrinterIsExcluded() {
        Candidate reserved = with(candidate("Reservada"), b -> b.reserved(true));
        Candidate maintenance = with(candidate("Manutenção"), b -> b.printerStatus("MANUTENCAO"));
        Candidate paused = with(candidate("Pausado"), b -> b.accepting(false));
        MatchResult r = Recomendador.match(FDM_PETG, List.of(reserved, maintenance, paused), WEIGHTS, AACD, 60);
        assertTrue(r.ranked().isEmpty());
        assertEquals(3, r.excluded().size());
    }

    @Test
    void closerAndLessLoadedPartnerRanksFirst() {
        Candidate near = with(candidate("Perto"), b -> b.location(-23.60, -46.66));
        Candidate farAndBusy = with(candidate("Longe"), b -> b.location(-23.70, -46.30).activeJobs(3));
        MatchResult r = Recomendador.match(FDM_PETG, List.of(farAndBusy, near), WEIGHTS, AACD, 60);
        assertEquals("Perto", r.ranked().get(0).candidate().orgName());
    }

    @Test
    void leadTimeLongerThanDeadlineLowersScoreAndIsExplained() {
        Candidate fast = with(candidate("Rápido"), b -> b.leadTime(5));
        Candidate slow = with(candidate("Lento"), b -> b.leadTime(40));
        MatchResult r = Recomendador.match(FDM_PETG, List.of(slow, fast), WEIGHTS, AACD, 60);
        assertEquals("Rápido", r.ranked().get(0).candidate().orgName());
        Ranked lento = r.ranked().get(1);
        assertTrue(lento.breakdown().stream().anyMatch(b -> b.explanation().contains("excede")));
    }

    @Test
    void missingLocationGetsNeutralScoreAndWarning() {
        Candidate c = with(candidate("Sem local"), b -> b.location(null, null));
        CriterionScore prox = Recomendador.match(FDM_PETG, List.of(c), WEIGHTS, AACD, 60).ranked().get(0)
                .breakdown().stream().filter(b -> b.criterion().equals("proximity")).findFirst().orElseThrow();
        assertEquals(0.5, prox.value());
        assertTrue(prox.explanation().contains("não informada"));
    }

    @Test
    void emptyResultWhenNoCandidates() {
        MatchResult r = Recomendador.match(FDM_PETG, List.of(), WEIGHTS, AACD, 60);
        assertTrue(r.ranked().isEmpty());
        assertTrue(r.excluded().isEmpty());
    }

    @Test
    void rankingIsDeterministicOnTies() {
        Candidate b = candidate("Bravo");
        Candidate a = with(candidate("Alfa"), x -> x.location(b.lat(), b.lng()));
        MatchResult first = Recomendador.match(FDM_PETG, List.of(b, a), WEIGHTS, AACD, 60);
        MatchResult second = Recomendador.match(FDM_PETG, List.of(a, b), WEIGHTS, AACD, 60);
        assertEquals("Alfa", first.ranked().get(0).candidate().orgName());
        assertEquals(first.ranked().stream().map(x -> x.candidate().orgName()).toList(),
                second.ranked().stream().map(x -> x.candidate().orgName()).toList());
    }

    @Test
    void requirementsLeftBlankDoNotFilter() {
        Criteria open = new Criteria(null, List.of(), null, null, TODAY);
        Candidate c = with(candidate("Qualquer"), b -> b.technology("SLA").materials(List.of("RESINA")));
        assertEquals(1, Recomendador.match(open, List.of(c), WEIGHTS, AACD, 60).ranked().size());
    }

    /** Builder só de teste para variar um campo por vez. */
    static final class CandidateBuilder {
        Candidate c;
        CandidateBuilder(Candidate c) { this.c = c; }
        CandidateBuilder accreditation(String s) { c = new Candidate(c.orgId(), c.orgName(), s, c.accepting(), c.weeklyHours(), c.leadTimeDays(), c.lat(), c.lng(), c.city(), c.activeJobs(), c.printerId(), c.printerName(), c.printerStatus(), c.reserved(), c.technology(), c.materials(), c.buildVolume()); return this; }
        CandidateBuilder accepting(boolean v) { c = new Candidate(c.orgId(), c.orgName(), c.accreditationStatus(), v, c.weeklyHours(), c.leadTimeDays(), c.lat(), c.lng(), c.city(), c.activeJobs(), c.printerId(), c.printerName(), c.printerStatus(), c.reserved(), c.technology(), c.materials(), c.buildVolume()); return this; }
        CandidateBuilder leadTime(Integer v) { c = new Candidate(c.orgId(), c.orgName(), c.accreditationStatus(), c.accepting(), c.weeklyHours(), v, c.lat(), c.lng(), c.city(), c.activeJobs(), c.printerId(), c.printerName(), c.printerStatus(), c.reserved(), c.technology(), c.materials(), c.buildVolume()); return this; }
        CandidateBuilder location(Double lat, Double lng) { c = new Candidate(c.orgId(), c.orgName(), c.accreditationStatus(), c.accepting(), c.weeklyHours(), c.leadTimeDays(), lat, lng, c.city(), c.activeJobs(), c.printerId(), c.printerName(), c.printerStatus(), c.reserved(), c.technology(), c.materials(), c.buildVolume()); return this; }
        CandidateBuilder activeJobs(int v) { c = new Candidate(c.orgId(), c.orgName(), c.accreditationStatus(), c.accepting(), c.weeklyHours(), c.leadTimeDays(), c.lat(), c.lng(), c.city(), v, c.printerId(), c.printerName(), c.printerStatus(), c.reserved(), c.technology(), c.materials(), c.buildVolume()); return this; }
        CandidateBuilder printerStatus(String v) { c = new Candidate(c.orgId(), c.orgName(), c.accreditationStatus(), c.accepting(), c.weeklyHours(), c.leadTimeDays(), c.lat(), c.lng(), c.city(), c.activeJobs(), c.printerId(), c.printerName(), v, c.reserved(), c.technology(), c.materials(), c.buildVolume()); return this; }
        CandidateBuilder reserved(boolean v) { c = new Candidate(c.orgId(), c.orgName(), c.accreditationStatus(), c.accepting(), c.weeklyHours(), c.leadTimeDays(), c.lat(), c.lng(), c.city(), c.activeJobs(), c.printerId(), c.printerName(), c.printerStatus(), v, c.technology(), c.materials(), c.buildVolume()); return this; }
        CandidateBuilder technology(String v) { c = new Candidate(c.orgId(), c.orgName(), c.accreditationStatus(), c.accepting(), c.weeklyHours(), c.leadTimeDays(), c.lat(), c.lng(), c.city(), c.activeJobs(), c.printerId(), c.printerName(), c.printerStatus(), c.reserved(), v, c.materials(), c.buildVolume()); return this; }
        CandidateBuilder materials(List<String> v) { c = new Candidate(c.orgId(), c.orgName(), c.accreditationStatus(), c.accepting(), c.weeklyHours(), c.leadTimeDays(), c.lat(), c.lng(), c.city(), c.activeJobs(), c.printerId(), c.printerName(), c.printerStatus(), c.reserved(), c.technology(), v, c.buildVolume()); return this; }
        CandidateBuilder volume(Volume v) { c = new Candidate(c.orgId(), c.orgName(), c.accreditationStatus(), c.accepting(), c.weeklyHours(), c.leadTimeDays(), c.lat(), c.lng(), c.city(), c.activeJobs(), c.printerId(), c.printerName(), c.printerStatus(), c.reserved(), c.technology(), c.materials(), v); return this; }
        Candidate build() { return c; }
    }
}
