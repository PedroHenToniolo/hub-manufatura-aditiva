package hub.banco;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.gridfs.GridFSBucket;
import com.mongodb.client.gridfs.GridFSBuckets;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReturnDocument;
import com.mongodb.client.model.Updates;
import org.bson.Document;

import java.util.concurrent.TimeUnit;

import static com.mongodb.client.model.Filters.eq;

/** Acesso às coleções e índices (documentacao/ESPECIFICACAO.md §4). */
public final class BancoDados {
    public final MongoDatabase database;
    public final MongoCollection<Document> users, sessions, resetTokens, organizations, printers,
            protocols, demands, audit, settings, counters;
    public final GridFSBucket files;

    public BancoDados(MongoClient client, String name) {
        database = client.getDatabase(name);
        users = database.getCollection("users");
        sessions = database.getCollection("sessions");
        resetTokens = database.getCollection("reset_tokens");
        organizations = database.getCollection("organizations");
        printers = database.getCollection("printers");
        protocols = database.getCollection("protocols");
        demands = database.getCollection("demands");
        audit = database.getCollection("audit_log");
        settings = database.getCollection("settings");
        counters = database.getCollection("counters");
        files = GridFSBuckets.create(database, "files");
    }

    public void ensureIndexes() {
        IndexOptions unique = new IndexOptions().unique(true);
        IndexOptions ttl = new IndexOptions().expireAfter(0L, TimeUnit.SECONDS);
        users.createIndex(Indexes.ascending("email"), unique);
        users.createIndex(Indexes.ascending("organizationId"));
        sessions.createIndex(Indexes.ascending("expiresAt"), ttl);
        sessions.createIndex(Indexes.ascending("userId"));
        resetTokens.createIndex(Indexes.ascending("expiresAt"), ttl);
        organizations.createIndex(Indexes.ascending("kind", "accreditation.status"));
        organizations.createIndex(Indexes.ascending("name"));
        printers.createIndex(Indexes.ascending("organizationId"));
        printers.createIndex(Indexes.ascending("status", "technology"));
        protocols.createIndex(Indexes.ascending("code"), unique);
        demands.createIndex(Indexes.ascending("code"), unique);
        demands.createIndex(Indexes.ascending("status", "dueDate"));
        demands.createIndex(Indexes.ascending("priority"));
        demands.createIndex(Indexes.ascending("assignedOrgId", "status"));
        demands.createIndex(Indexes.ascending("assignments.organizationId"));
        demands.createIndex(Indexes.descending("updatedAt"));
        // Ordenação padrão da lista (encerradas por último, prioridade, prazo).
        demands.createIndex(Indexes.compoundIndex(Indexes.ascending("finalRank"), Indexes.descending("priorityRank"),
                Indexes.ascending("dueDate", "code")));
        // Períodos dos relatórios.
        demands.createIndex(Indexes.ascending("createdAt"));
        demands.createIndex(Indexes.ascending("completedAt"));
        demands.createIndex(Indexes.ascending("inspections.at"));
        demands.createIndex(Indexes.ascending("assignments.endedAt"));
        printers.createIndex(Indexes.ascending("reservedFor"));
        audit.createIndex(Indexes.descending("at"));
        audit.createIndex(Indexes.ascending("entityType", "entityId"));
        audit.createIndex(Indexes.ascending("actorId"));
        audit.createIndex(Indexes.ascending("actorEmail", "at"));
        database.getCollection("files.files").createIndex(Indexes.ascending("metadata.ownerId"));
    }

    /** Sequência atômica para códigos legíveis (ex.: DEM-2026-0001). */
    public long nextSequence(String key) {
        Document d = counters.findOneAndUpdate(eq("_id", key), Updates.inc("value", 1L),
                new FindOneAndUpdateOptions().upsert(true).returnDocument(ReturnDocument.AFTER));
        return d.get("value", Number.class).longValue();
    }
}
