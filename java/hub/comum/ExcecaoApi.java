package hub.comum;

import java.util.Map;

/** Erro de negócio ou de acesso que vira uma resposta JSON com status HTTP. */
public class ExcecaoApi extends RuntimeException {
    private final int status;
    private final String code;
    private final Map<String, String> fields;

    public ExcecaoApi(int status, String code, String message, Map<String, String> fields) {
        super(message);
        this.status = status;
        this.code = code;
        this.fields = fields == null ? Map.of() : Map.copyOf(fields);
    }

    public ExcecaoApi(int status, String code, String message) {
        this(status, code, message, null);
    }

    public int status() { return status; }
    public String code() { return code; }
    public Map<String, String> fields() { return fields; }

    public static ExcecaoApi validation(Map<String, String> fields) {
        return new ExcecaoApi(400, "VALIDATION", "Verifique os campos destacados.", fields);
    }

    public static ExcecaoApi badRequest(String message) {
        return new ExcecaoApi(400, "BAD_REQUEST", message);
    }

    public static ExcecaoApi unauthorized() {
        return new ExcecaoApi(401, "UNAUTHENTICATED", "Sessão ausente ou expirada. Entre novamente.");
    }

    public static ExcecaoApi forbidden() {
        return new ExcecaoApi(403, "FORBIDDEN", "Você não tem permissão para esta ação.");
    }

    /** @param what substantivo do recurso ("Demanda", "Arquivo"); a concordância segue a primeira palavra. */
    public static ExcecaoApi notFound(String what) {
        String first = what.split(" ")[0].toLowerCase();
        boolean feminine = first.endsWith("a") || first.endsWith("ão");
        return new ExcecaoApi(404, "NOT_FOUND", what + (feminine ? " não encontrada." : " não encontrado."));
    }

    public static ExcecaoApi conflict(String message) {
        return new ExcecaoApi(409, "CONFLICT", message);
    }

    /** Regra de negócio não atendida (pré-requisito ausente). */
    public static ExcecaoApi rule(String message) {
        return new ExcecaoApi(422, "BUSINESS_RULE", message);
    }
}
