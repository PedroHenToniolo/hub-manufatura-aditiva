package hub.arquivos;

import com.mongodb.client.gridfs.model.GridFSFile;
import com.mongodb.client.gridfs.model.GridFSUploadOptions;
import hub.banco.BancoDados;
import hub.comum.ExcecaoApi;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

import static com.mongodb.client.model.Filters.eq;

/** Arquivos no GridFS com limite de tamanho, lista de extensões e SHA-256 (ADR-004). */
public final class ArmazenamentoArquivos {
    private final BancoDados db;
    private final long maxBytes;

    public ArmazenamentoArquivos(BancoDados db, long maxBytes) {
        this.db = db;
        this.maxBytes = maxBytes;
    }

    public record Incoming(String filename, long size, InputStream content) {}

    /** Grava o arquivo e devolve a referência {fileId, name, sha256, size} para embutir nos registros. */
    public Document store(Incoming file, List<String> allowedExtensions, Document metadata) {
        if (file == null) throw ExcecaoApi.badRequest("Selecione um arquivo.");
        String name = sanitize(file.filename());
        String ext = extension(name);
        if (!allowedExtensions.contains(ext)) {
            throw ExcecaoApi.badRequest("Extensão ." + ext + " não permitida. Aceitas: " + String.join(", ", allowedExtensions) + ".");
        }
        if (file.size() <= 0) throw ExcecaoApi.badRequest("Arquivo vazio.");
        if (file.size() > maxBytes) {
            throw new ExcecaoApi(413, "TOO_LARGE", "Arquivo maior que o limite de " + (maxBytes / 1024 / 1024) + " MB.");
        }
        MessageDigest sha = sha256();
        try (DigestInputStream in = new DigestInputStream(file.content(), sha)) {
            ObjectId id = db.files.uploadFromStream(name, in, new GridFSUploadOptions().metadata(metadata));
            String hash = HexFormat.of().formatHex(sha.digest());
            db.database.getCollection("files.files").updateOne(eq("_id", id),
                    new Document("$set", new Document("metadata.sha256", hash)));
            return new Document("fileId", id).append("name", name).append("sha256", hash).append("size", file.size());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Falha ao gravar arquivo", e);
        }
    }

    public GridFSFile find(ObjectId id) {
        GridFSFile f = db.files.find(eq("_id", id)).first();
        if (f == null) throw ExcecaoApi.notFound("Arquivo");
        return f;
    }

    public InputStream open(ObjectId id) { return db.files.openDownloadStream(id); }

    /** Remove arquivo recém-gravado cujo registro não chegou a ser salvo (evita órfãos no GridFS). */
    public void discard(ObjectId id) { db.files.delete(id); }

    /** Anexo com nome ASCII de reserva e o nome original em UTF-8 (RFC 6266 / RFC 5987). */
    public static String contentDisposition(String filename) {
        String ascii = filename.replaceAll("[^\\x20-\\x7E]|[\"\\\\;]", "_");
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
    }

    static String sanitize(String filename) {
        String base = filename == null ? "arquivo" : filename.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[^\\p{L}\\p{N}._\\- ()]", "_").strip();
        if (base.isEmpty() || base.startsWith(".")) base = "arquivo" + base;
        return base.length() > 120 ? base.substring(base.length() - 120) : base;
    }

    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
