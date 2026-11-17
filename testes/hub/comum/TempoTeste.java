package hub.comum;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TempoTeste {

    @Test
    void dayBoundariesFollowSaoPauloTimeNotUtc() {
        assertEquals(Instant.parse("2026-10-31T03:00:00Z"), Tempo.startOfDay(LocalDate.of(2026, 10, 31)).toInstant());
    }

    @Test
    void endOfPeriodIsExclusiveStartOfNextLocalDay() {
        // Concluída às 22:30 de 31/10 em São Paulo (01:30Z de 01/11) ainda pertence ao dia 31/10.
        assertEquals(Instant.parse("2026-11-01T03:00:00Z"), Tempo.endOfDayExclusive(LocalDate.of(2026, 10, 31)).toInstant());
    }
}
