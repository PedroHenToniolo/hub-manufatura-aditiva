package hub.comum;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Janela deslizante em memória por chave (ex.: IP + rota). Suficiente para uma única instância. */
public final class LimitadorTaxa {
    private final int limit;
    private final long windowMillis;
    private final Clock clock;
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public LimitadorTaxa(int limit, long windowMillis, Clock clock) {
        this.limit = limit;
        this.windowMillis = windowMillis;
        this.clock = clock;
    }

    /** Conta a tentativa e recusa se o limite da janela já foi atingido. */
    public void check(String key) {
        ensureAllowed(key);
        record(key);
    }

    /** Recusa sem contar (para limites que só contam falhas). */
    public void ensureAllowed(String key) {
        Deque<Long> q = hits.get(key);
        if (q == null) return;
        synchronized (q) {
            prune(q);
            if (q.size() >= limit) {
                throw new ExcecaoApi(429, "RATE_LIMITED", "Muitas tentativas. Aguarde alguns minutos e tente novamente.");
            }
        }
    }

    public void record(String key) {
        Deque<Long> q = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            prune(q);
            q.addLast(clock.millis());
        }
        if (hits.size() > 10_000) hits.entrySet().removeIf(e -> e.getValue().isEmpty());
    }

    private void prune(Deque<Long> q) {
        long now = clock.millis();
        while (!q.isEmpty() && q.peekFirst() <= now - windowMillis) q.pollFirst();
    }
}
