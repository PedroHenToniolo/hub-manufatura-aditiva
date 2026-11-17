package hub.comum;

import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoCollection;
import org.bson.Document;
import org.bson.conversions.Bson;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Paginação limitada (máx. 100 itens por página). */
public record Pagina(int page, int size) {
    public static final int MAX_SIZE = 100;

    public static Pagina of(String page, String size) {
        return new Pagina(clamp(page, 1, 1, 100_000), clamp(size, 20, 1, MAX_SIZE));
    }

    public int skip() { return (page - 1) * size; }

    public Document query(MongoCollection<Document> collection, Bson filter, Bson sort, Bson projection,
                          Function<Document, Object> mapper) {
        long total = collection.countDocuments(filter);
        FindIterable<Document> found = collection.find(filter).sort(sort).skip(skip()).limit(size);
        if (projection != null) found = found.projection(projection);
        List<Object> items = new ArrayList<>();
        for (Document d : found) items.add(mapper.apply(d));
        return result(items, total);
    }

    public Document result(List<?> items, long total) {
        return new Document("items", items).append("page", page).append("size", size).append("total", total)
                .append("pages", (total + size - 1) / size);
    }

    private static int clamp(String raw, int fallback, int min, int max) {
        try {
            return raw == null ? fallback : Math.max(min, Math.min(max, Integer.parseInt(raw)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
