package hub.comum;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Leitura validada do corpo JSON. Cada getter só aceita o tipo esperado: um objeto
 * como {"$ne": null} no lugar de uma string vira erro, nunca chega a uma consulta.
 * Erros são acumulados e lançados juntos em {@link #validate()}.
 */
public final class CorpoRequisicao {
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,190}\\.[^@\\s]{2,}$");

    private final Map<String, Object> data;
    private final Map<String, String> errors;
    private final String prefix;

    private CorpoRequisicao(Map<String, Object> data, Map<String, String> errors, String prefix) {
        this.data = data;
        this.errors = errors;
        this.prefix = prefix;
    }

    public static CorpoRequisicao parse(String json) {
        if (json == null || json.isBlank()) return new CorpoRequisicao(Map.of(), new LinkedHashMap<>(), "");
        try {
            Object parsed = Json.MAPPER.readValue(json, Object.class);
            if (!(parsed instanceof Map<?, ?>)) throw ExcecaoApi.badRequest("O corpo da requisição deve ser um objeto JSON.");
            return new CorpoRequisicao(Json.MAPPER.convertValue(parsed, new TypeReference<Map<String, Object>>() {}), new LinkedHashMap<>(), "");
        } catch (JsonProcessingException e) {
            throw ExcecaoApi.badRequest("JSON inválido.");
        }
    }

    public boolean has(String field) { return data.get(field) != null; }

    public String text(String field, int min, int max) {
        String v = optText(field, max);
        if (v == null) {
            errorIfAbsent(field, "Campo obrigatório.");
            return null;
        }
        if (v.length() < min) return error(field, "Informe ao menos " + Plural.of(min, "caractere", "caracteres") + ".");
        return v;
    }

    public String optText(String field, int max) {
        Object raw = data.get(field);
        if (raw == null) return null;
        if (!(raw instanceof String s)) return error(field, "Deve ser um texto.");
        String v = s.strip();
        if (v.isEmpty()) return null;
        if (v.length() > max) return error(field, "Máximo de " + max + " caracteres.");
        return v;
    }

    public String email(String field, boolean required) {
        String v = required ? text(field, 3, 254) : optText(field, 254);
        if (v != null && !EMAIL.matcher(v).matches()) return error(field, "E-mail inválido.");
        return v == null ? null : v.toLowerCase();
    }

    public Integer integer(String field, int min, int max) {
        if (!has(field)) {
            errorIfAbsent(field, "Campo obrigatório.");
            return null;
        }
        return optInteger(field, min, max);
    }

    public Integer optInteger(String field, int min, int max) {
        Object raw = data.get(field);
        if (raw == null) return null;
        if (!(raw instanceof Integer i)) return error(field, "Deve ser um número inteiro.");
        if (i < min || i > max) return error(field, "Deve estar entre " + min + " e " + max + ".");
        return i;
    }

    public Double optDouble(String field, double min, double max) {
        Object raw = data.get(field);
        if (raw == null) return null;
        if (!(raw instanceof Number n)) return error(field, "Deve ser um número.");
        double d = n.doubleValue();
        if (Double.isNaN(d) || d < min || d > max) return error(field, "Deve estar entre " + min + " e " + max + ".");
        return d;
    }

    public boolean bool(String field, boolean defaultValue) {
        Object raw = data.get(field);
        if (raw == null) return defaultValue;
        if (!(raw instanceof Boolean b)) {
            error(field, "Deve ser verdadeiro ou falso.");
            return defaultValue;
        }
        return b;
    }

    public <E extends Enum<E>> E enumOf(String field, Class<E> type) {
        if (!has(field)) {
            errorIfAbsent(field, "Campo obrigatório.");
            return null;
        }
        return optEnum(field, type);
    }

    public <E extends Enum<E>> E optEnum(String field, Class<E> type) {
        Object raw = data.get(field);
        if (raw == null || "".equals(raw)) return null;
        if (raw instanceof String s) {
            for (E e : type.getEnumConstants()) if (e.name().equals(s)) return e;
        }
        return error(field, "Opção inválida.");
    }

    public LocalDate date(String field) {
        if (!has(field)) {
            errorIfAbsent(field, "Campo obrigatório.");
            return null;
        }
        return optDate(field);
    }

    public LocalDate optDate(String field) {
        Object raw = data.get(field);
        if (raw == null || "".equals(raw)) return null;
        if (raw instanceof String s) {
            try {
                return LocalDate.parse(s);
            } catch (DateTimeParseException ignored) {
                // cai no erro abaixo
            }
        }
        return error(field, "Data inválida (use AAAA-MM-DD).");
    }

    /** Lista de textos; ausente = lista vazia. Remove duplicados mantendo a ordem. */
    public List<String> textList(String field, int maxItems, int maxLength) {
        Object raw = data.get(field);
        if (raw == null) return List.of();
        if (!(raw instanceof List<?> list)) return errorList(field, "Deve ser uma lista.");
        if (list.size() > maxItems) return errorList(field, "Máximo de " + maxItems + " itens.");
        List<String> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof String s) || s.isBlank() || s.strip().length() > maxLength) {
                return errorList(field, "Itens inválidos.");
            }
            if (!out.contains(s.strip())) out.add(s.strip());
        }
        return out;
    }

    /** Objeto aninhado; ausente = objeto vazio (os campos obrigatórios dele acusam erro). */
    public CorpoRequisicao child(String field) {
        Object raw = data.get(field);
        if (raw != null && !(raw instanceof Map<?, ?>)) error(field, "Deve ser um objeto.");
        Map<String, Object> sub = raw instanceof Map<?, ?> m ? castMap(m) : Map.of();
        return new CorpoRequisicao(sub, errors, prefix + field + ".");
    }

    /** Lista de objetos aninhados. */
    public List<CorpoRequisicao> children(String field, int maxItems) {
        Object raw = data.get(field);
        if (raw == null) return List.of();
        if (!(raw instanceof List<?> list) || list.size() > maxItems) {
            error(field, "Lista inválida (máximo " + maxItems + " itens).");
            return List.of();
        }
        List<CorpoRequisicao> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof Map<?, ?> m)) {
                error(field, "Itens inválidos.");
                return List.of();
            }
            out.add(new CorpoRequisicao(castMap(m), errors, prefix + field + "[" + i + "]."));
        }
        return out;
    }

    /** Registra um erro de regra calculado fora dos getters. */
    public void reject(String field, String message) { errors.putIfAbsent(prefix + field, message); }

    public void validate() {
        if (!errors.isEmpty()) throw ExcecaoApi.validation(errors);
    }

    private void errorIfAbsent(String field, String message) { errors.putIfAbsent(prefix + field, message); }

    private <T> T error(String field, String message) {
        errors.putIfAbsent(prefix + field, message);
        return null;
    }

    private List<String> errorList(String field, String message) {
        errors.putIfAbsent(prefix + field, message);
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> m) { return (Map<String, Object>) m; }
}
