package hub.common;

/** Concordância de número nas mensagens: "1 impressora ativa", "3 impressoras ativas", "0 dias". */
public final class Plural {
    private Plural() {}

    public static String of(long count, String one, String many) {
        return count + " " + (count == 1 ? one : many);
    }
}
