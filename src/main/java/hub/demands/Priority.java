package hub.demands;

public enum Priority {
    BAIXA("Baixa", 1), MEDIA("Média", 2), ALTA("Alta", 3), URGENTE("Urgente", 4);

    public final String label;
    public final int rank;

    Priority(String label, int rank) {
        this.label = label;
        this.rank = rank;
    }
}
