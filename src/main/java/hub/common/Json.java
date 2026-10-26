package hub.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Json {
    private Json() {}

    public static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    /**
     * Converte documentos do MongoDB para a forma da API: {@code _id → id}, ObjectId → texto,
     * Date → instante ISO-8601. Aplica-se recursivamente a mapas e listas.
     */
    public static Object api(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((k, v) -> out.put("_id".equals(k) ? "id" : String.valueOf(k), api(v)));
            return out;
        }
        if (value instanceof Collection<?> list) return list.stream().map(Json::api).toList();
        if (value instanceof ObjectId id) return id.toHexString();
        if (value instanceof Date date) return date.toInstant().toString();
        return value;
    }

    public static Document doc(Object... keyValues) {
        Document d = new Document();
        for (int i = 0; i < keyValues.length; i += 2) d.append((String) keyValues[i], keyValues[i + 1]);
        return d;
    }
}
