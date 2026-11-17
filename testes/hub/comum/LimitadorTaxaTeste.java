package hub.comum;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class LimitadorTaxaTeste {

    static final class MutableClock extends Clock {
        long millis = 0;
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(millis); }
    }

    @Test
    void blocksAfterLimitWithinWindowAndRecoversAfterIt() {
        MutableClock clock = new MutableClock();
        LimitadorTaxa limiter = new LimitadorTaxa(3, 1000, clock);
        limiter.check("ip");
        limiter.check("ip");
        limiter.check("ip");
        assertEquals(429, assertThrows(ExcecaoApi.class, () -> limiter.check("ip")).status());
        limiter.check("outro-ip");
        clock.millis = 1001;
        assertDoesNotThrow(() -> limiter.check("ip"));
    }
}
