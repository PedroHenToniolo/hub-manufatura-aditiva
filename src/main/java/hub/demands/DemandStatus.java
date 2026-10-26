package hub.demands;

public enum DemandStatus {
    RASCUNHO("Rascunho"),
    ABERTA("Demanda aberta"),
    AGUARDANDO_ACEITE("Aguardando aceite"),
    ATRIBUIDA("Atribuída"),
    EM_PRODUCAO("Em produção"),
    AGUARDANDO_INSPECAO("Aguardando inspeção"),
    RETRABALHO("Retrabalho solicitado"),
    REPROVADA("Reprovada"),
    APROVADA("Aprovada"),
    ENTREGA_REGISTRADA("Entrega registrada"),
    CONCLUIDA("Concluída"),
    CANCELADA("Cancelada");

    public final String label;

    /** Nomes das situações em que o trabalho está com um parceiro (reserva de impressora, carga, downloads). */
    public static final java.util.List<String> WITH_PARTNER = java.util.Arrays.stream(values())
            .filter(DemandStatus::isWithPartner).map(Enum::name).toList();

    DemandStatus(String label) { this.label = label; }

    public boolean isFinal() { return this == CONCLUIDA || this == CANCELADA; }

    /** Trabalho em mãos de um parceiro (conta para carga e reserva de impressora). */
    public boolean isWithPartner() {
        return this == AGUARDANDO_ACEITE || this == ATRIBUIDA || this == EM_PRODUCAO
                || this == AGUARDANDO_INSPECAO || this == RETRABALHO;
    }
}
