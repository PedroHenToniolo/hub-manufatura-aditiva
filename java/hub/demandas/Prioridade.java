package hub.demandas;

public enum Prioridade {
    BAIXA("Baixa", 1), MEDIA("Média", 2), ALTA("Alta", 3), URGENTE("Urgente", 4);

    public final String label;
    public final int rank;

    Prioridade(String label, int rank) {
        this.label = label;
        this.rank = rank;
    }
}
