package hub.autenticacao;

public enum Perfil {
    ADMIN("Administrador"),
    AACD_STAFF("Equipe AACD"),
    AACD_TECH("Responsável técnico/clínico AACD"),
    PARTNER("Parceiro produtor");

    public final String label;

    Perfil(String label) { this.label = label; }
}
