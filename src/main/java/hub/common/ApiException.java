package hub.common;

import java.util.Map;

/** Erro de negócio ou de acesso que vira uma resposta JSON com status HTTP. */
public class ApiException extends RuntimeException {
    private final int status;
    private final String code;
    private final Map<String, String> fields;

    public ApiException(int status, String code, String message, Map<String, String> fields) {
        super(message);
        this.status = status;
        this.code = code;
        this.fields = fields == null ? Map.of() : Map.copyOf(fields);
    }

    public ApiException(int status, String code, String message) {
        this(status, code, message, null);
    }

    public int status() { return status; }
    public String code() { return code; }
    public Map<String, String> fields() { return fields; }

    public static ApiException validation(Map<String, String> fields) {
        return new ApiException(400, "VALIDATION", "Verifique os campos destacados.", fields);
    }

    public static ApiException badRequest(String message) {
        return new ApiException(400, "BAD_REQUEST", message);
    }

    public static ApiException unauthorized() {
        return new ApiException(401, "UNAUTHENTICATED", "Sessão ausente ou expirada. Entre novamente.");
    }

    public static ApiException forbidden() {
        return new ApiException(403, "FORBIDDEN", "Você não tem permissão para esta ação.");
    }

    /** @param what substantivo do recurso ("Demanda", "Arquivo"); a concordância segue a primeira palavra. */
    public static ApiException notFound(String what) {
        String first = what.split(" ")[0].toLowerCase();
        boolean feminine = first.endsWith("a") || first.endsWith("ão");
        return new ApiException(404, "NOT_FOUND", what + (feminine ? " não encontrada." : " não encontrado."));
    }

    public static ApiException conflict(String message) {
        return new ApiException(409, "CONFLICT", message);
    }

    /** Regra de negócio não atendida (pré-requisito ausente). */
    public static ApiException rule(String message) {
        return new ApiException(422, "BUSINESS_RULE", message);
    }
}
