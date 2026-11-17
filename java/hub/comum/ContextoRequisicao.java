package hub.comum;

/** Dados da requisição corrente para auditoria e logs (definidos no filtro de entrada). */
public final class ContextoRequisicao {
    private ContextoRequisicao() {}

    private record Data(String requestId, String ip) {}

    private static final ThreadLocal<Data> CURRENT = new ThreadLocal<>();

    public static void set(String requestId, String ip) { CURRENT.set(new Data(requestId, ip)); }

    public static void clear() { CURRENT.remove(); }

    public static String ip() {
        Data d = CURRENT.get();
        return d == null ? null : d.ip();
    }

    public static String requestId() {
        Data d = CURRENT.get();
        return d == null ? null : d.requestId();
    }
}
