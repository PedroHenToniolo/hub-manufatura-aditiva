package hub.comum;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

/** Datas de calendário da operação são as de São Paulo (prazos, períodos de relatório e de auditoria). */
public final class Tempo {
    private Tempo() {}

    public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    public static LocalDate today() { return LocalDate.now(ZONE); }

    public static Date startOfDay(LocalDate day) { return Date.from(day.atStartOfDay(ZONE).toInstant()); }

    /** Limite superior exclusivo de um período que termina em {@code day}. */
    public static Date endOfDayExclusive(LocalDate day) { return startOfDay(day.plusDays(1)); }
}
