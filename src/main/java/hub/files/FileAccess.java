package hub.files;

import com.mongodb.client.gridfs.model.GridFSFile;
import hub.audit.Audit;
import hub.auth.CurrentUser;
import hub.auth.Permission;
import hub.auth.Role;
import hub.common.ApiException;
import hub.common.Db;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.List;

import static com.mongodb.client.model.Filters.*;

/** Autoriza downloads conforme o dono do arquivo e o vínculo do usuário com ele. */
public final class FileAccess {
    private static final List<String> PARTNER_CAN_DOWNLOAD =
            List.of("AGUARDANDO_ACEITE", "ATRIBUIDA", "EM_PRODUCAO", "AGUARDANDO_INSPECAO", "RETRABALHO");

    private final Db db;
    private final FileStore store;
    private final Audit audit;

    public FileAccess(Db db, FileStore store, Audit audit) {
        this.db = db;
        this.store = store;
        this.audit = audit;
    }

    public GridFSFile authorize(CurrentUser user, ObjectId fileId) {
        GridFSFile file = store.find(fileId);
        Document meta = file.getMetadata() == null ? new Document() : file.getMetadata();
        ObjectId owner = meta.getObjectId("ownerId");
        boolean allowed = switch (String.valueOf(meta.getString("ownerType"))) {
            case "PROTOCOL" -> Permission.PROTOCOL_VIEW.allows(user) || partnerHasActiveJob(user,
                    eq("protocol.snapshot.files.fileId", fileId));
            case "DEMAND" -> Permission.DEMAND_VIEW.allows(user) || partnerHasActiveJob(user, and(eq("_id", owner),
                    or(elemMatch("assignments", and(eq("organizationId", user.organizationId()), eq("endedAt", null),
                                    eq("files.fileId", fileId))),
                            elemMatch("evidence", and(eq("fileId", fileId), eq("organizationId", user.organizationId()))))));
            case "ORG" -> Permission.NETWORK_VIEW.allows(user) || user.isPartnerOf(owner);
            default -> false;
        };
        if (!allowed) {
            audit.record(user, "FILE_DOWNLOAD_DENIED", "file", fileId, null);
            throw user.has(Role.PARTNER) ? ApiException.notFound("Arquivo") : ApiException.forbidden();
        }
        audit.record(user, "FILE_DOWNLOADED", "file", fileId,
                new Document("name", file.getFilename()).append("ownerType", meta.getString("ownerType")).append("ownerId", owner));
        return file;
    }

    private boolean partnerHasActiveJob(CurrentUser user, org.bson.conversions.Bson condition) {
        if (!user.has(Role.PARTNER) || user.organizationId() == null) return false;
        return db.demands.find(and(eq("assignedOrgId", user.organizationId()), in("status", PARTNER_CAN_DOWNLOAD), condition))
                .projection(new Document("_id", 1)).first() != null;
    }
}
