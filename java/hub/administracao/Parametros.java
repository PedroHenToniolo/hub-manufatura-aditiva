package hub.administracao;

import com.mongodb.client.model.ReplaceOptions;
import hub.banco.BancoDados;
import hub.comum.CorpoRequisicao;
import hub.parceiros.PreVerificacao.Requirements;
import hub.recomendacao.Recomendador.GeoPoint;
import hub.recomendacao.Recomendador.Volume;
import hub.recomendacao.Recomendador.Weights;
import org.bson.Document;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.mongodb.client.model.Filters.eq;

/**
 * Configurações operacionais (documento único). Os valores padrão são operacionais e ajustáveis;
 * requisitos técnicos de credenciamento começam vazios ("não configurado"), conforme a SPEC A3.
 */
public final class Parametros {
    public static final List<String> PARTNER_TYPES = List.of("UNIVERSIDADE", "FABLAB", "EMPRESA", "VOLUNTARIO");

    /** Centro aproximado dos municípios, usado só para estimar proximidade quando não há coordenadas. */
    public static final Map<String, double[]> MUNICIPALITIES = Map.of(
            "Santo André", new double[]{-23.6639, -46.5383},
            "São Bernardo do Campo", new double[]{-23.6914, -46.5646},
            "São Caetano do Sul", new double[]{-23.6229, -46.5548},
            "Diadema", new double[]{-23.6861, -46.6228},
            "Mauá", new double[]{-23.6677, -46.4613},
            "Ribeirão Pires", new double[]{-23.7067, -46.4058},
            "Rio Grande da Serra", new double[]{-23.7439, -46.3972},
            "São Paulo", new double[]{-23.5505, -46.6333});

    private final BancoDados db;
    private volatile Document cache;

    public Parametros(BancoDados db) { this.db = db; }

    public static Document defaults() {
        return new Document("_id", "global")
                .append("technologies", List.of("FDM", "SLA", "SLS", "MJF"))
                .append("materials", List.of("PLA", "PETG", "ABS", "TPU", "PA12", "RESINA"))
                .append("precheck", new Document("acceptedTechnologies", List.of())
                        .append("acceptedMaterials", List.of())
                        .append("minBuildVolume", null)
                        .append("minPrinters", 1))
                .append("matching", new Document("weights", new Document("availability", 30).append("deadline", 30)
                        .append("proximity", 25).append("load", 15))
                        .append("deliveryPoint", new Document("label", "Centro de São Paulo (valor padrão, troque pelo endereço de entrega da AACD)")
                                .append("lat", -23.5505).append("lng", -46.6333))
                        .append("proximityRadiusKm", 60))
                .append("uploads", new Document("allowedExtensions", List.of("stl", "3mf", "obj", "gcode", "pdf", "png", "jpg", "jpeg", "txt")));
    }

    /** Lido uma vez e mantido em memória; {@link #update} renova (instância única, ver OPERACAO.md). */
    public Document get() {
        Document current = cache;
        if (current != null) return current;
        Document stored = db.settings.find(eq("_id", "global")).first();
        if (stored == null) {
            stored = defaults();
            db.settings.replaceOne(eq("_id", "global"), stored, new ReplaceOptions().upsert(true));
        }
        cache = stored;
        return stored;
    }

    public Document update(CorpoRequisicao b) {
        Document current = get();
        List<String> technologies = b.textList("technologies", 20, 30);
        List<String> materials = b.textList("materials", 50, 40);
        CorpoRequisicao pre = b.child("precheck");
        List<String> acceptedTech = pre.textList("acceptedTechnologies", 20, 30);
        List<String> acceptedMat = pre.textList("acceptedMaterials", 50, 40);
        Integer minPrinters = pre.integer("minPrinters", 1, 50);
        Document minVolume = volume(pre.child("minBuildVolume"), pre.has("minBuildVolume"));
        CorpoRequisicao match = b.child("matching");
        CorpoRequisicao w = match.child("weights");
        Document weights = new Document("availability", w.integer("availability", 0, 100))
                .append("deadline", w.integer("deadline", 0, 100))
                .append("proximity", w.integer("proximity", 0, 100))
                .append("load", w.integer("load", 0, 100));
        CorpoRequisicao dp = match.child("deliveryPoint");
        Document deliveryPoint = new Document("label", dp.text("label", 2, 120))
                .append("lat", dp.optDouble("lat", -90, 90)).append("lng", dp.optDouble("lng", -180, 180));
        if (!dp.has("lat") || !dp.has("lng")) dp.reject("lat", "Informe latitude e longitude do ponto de entrega.");
        Integer radius = match.integer("proximityRadiusKm", 1, 1000);
        List<String> extensions = b.child("uploads").textList("allowedExtensions", 30, 10);
        if (technologies.isEmpty()) b.reject("technologies", "Informe ao menos uma tecnologia.");
        if (materials.isEmpty()) b.reject("materials", "Informe ao menos um material.");
        if (extensions.isEmpty()) b.reject("uploads.allowedExtensions", "Informe ao menos uma extensão.");
        if (!technologies.containsAll(acceptedTech)) pre.reject("acceptedTechnologies", "Use tecnologias do catálogo.");
        if (!materials.containsAll(acceptedMat)) pre.reject("acceptedMaterials", "Use materiais do catálogo.");
        b.validate();
        if (weights.values().stream().mapToInt(v -> (Integer) v).sum() == 0) {
            b.reject("matching.weights", "Ao menos um peso deve ser maior que zero.");
            b.validate();
        }
        Document updated = new Document("_id", "global")
                .append("technologies", technologies.stream().map(String::toUpperCase).toList())
                .append("materials", materials.stream().map(String::toUpperCase).toList())
                .append("precheck", new Document("acceptedTechnologies", acceptedTech.stream().map(String::toUpperCase).toList())
                        .append("acceptedMaterials", acceptedMat.stream().map(String::toUpperCase).toList())
                        .append("minBuildVolume", minVolume).append("minPrinters", minPrinters))
                .append("matching", new Document("weights", weights).append("deliveryPoint", deliveryPoint)
                        .append("proximityRadiusKm", radius))
                .append("uploads", new Document("allowedExtensions",
                        extensions.stream().map(e -> e.toLowerCase().replace(".", "")).toList()));
        db.settings.replaceOne(eq("_id", current.get("_id")), updated, new ReplaceOptions().upsert(true));
        cache = updated;
        return updated;
    }

    /** Volume opcional {x,y,z} em mm; devolve null se ausente. */
    public static Document volume(CorpoRequisicao v, boolean present) {
        if (!present) return null;
        Integer x = v.integer("x", 1, 5000), y = v.integer("y", 1, 5000), z = v.integer("z", 1, 5000);
        return x == null || y == null || z == null ? null : new Document("x", x).append("y", y).append("z", z);
    }

    /** Requisitos técnicos {technology, materials, minVolume}, validados contra o catálogo. Tudo opcional. */
    public Document parseRequirements(CorpoRequisicao r) {
        String technology = r.optText("technology", 30);
        if (technology != null && !technologies().contains(technology)) r.reject("technology", "Tecnologia fora do catálogo.");
        List<String> materials = r.textList("materials", 20, 40);
        if (!materials().containsAll(materials)) r.reject("materials", "Materiais fora do catálogo.");
        return new Document("technology", technology).append("materials", materials)
                .append("minVolume", volume(r.child("minVolume"), r.has("minVolume")));
    }

    public static Volume toVolume(Object raw) {
        if (!(raw instanceof Document d)) return null;
        return new Volume(d.getInteger("x"), d.getInteger("y"), d.getInteger("z"));
    }

    public Requirements precheckRequirements() {
        Document p = get().get("precheck", Document.class);
        return new Requirements(p.getList("acceptedTechnologies", String.class),
                p.getList("acceptedMaterials", String.class), toVolume(p.get("minBuildVolume")),
                p.getInteger("minPrinters", 1));
    }

    public Weights weights() {
        Document w = matching().get("weights", Document.class);
        return new Weights(w.getInteger("availability"), w.getInteger("deadline"), w.getInteger("proximity"), w.getInteger("load"));
    }

    public GeoPoint deliveryPoint() {
        Document p = matching().get("deliveryPoint", Document.class);
        return new GeoPoint(p.getDouble("lat"), p.getDouble("lng"));
    }

    public double proximityRadiusKm() { return matching().getInteger("proximityRadiusKm", 60); }

    public List<String> allowedExtensions() {
        return new ArrayList<>(get().get("uploads", Document.class).getList("allowedExtensions", String.class));
    }

    public List<String> technologies() { return get().getList("technologies", String.class); }

    public List<String> materials() { return get().getList("materials", String.class); }

    private Document matching() { return get().get("matching", Document.class); }
}
