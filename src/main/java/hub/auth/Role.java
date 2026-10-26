package hub.auth;

public enum Role {
    ADMIN("Administrador"),
    AACD_STAFF("Equipe AACD"),
    AACD_TECH("Responsável técnico/clínico AACD"),
    PARTNER("Parceiro produtor");

    public final String label;

    Role(String label) { this.label = label; }
}
