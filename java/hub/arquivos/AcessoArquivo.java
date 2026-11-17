package hub.arquivos;

import com.mongodb.client.gridfs.model.GridFSFile;
import hub.auditoria.Auditoria;
import hub.autenticacao.Perfil;
import hub.autenticacao.Permissao;
import hub.autenticacao.UsuarioAtual;
import hub.banco.BancoDados;
import hub.comum.ExcecaoApi;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.List;

import static com.mongodb.client.model.Filters.*;

/** Autoriza downloads conforme o dono do arquivo e o vínculo do usuário com ele. */
public final class AcessoArquivo {
    private static final List<String> PARTNER_CAN_DOWNLOAD =
            hub.demandas.StatusDemanda.WITH_PARTNER;

    private final BancoDados db;
    private final ArmazenamentoArquivos store;
    private final Auditoria audit;

    public AcessoArquivo(BancoDados db, ArmazenamentoArquivos store, Auditoria audit) {
        this.db = db;
        this.store = store;
        this.audit = audit;
    }

    public GridFSFile authorize(UsuarioAtual user, ObjectId fileId) {
        GridFSFile file = store.find(fileId);
        Document meta = file.getMetadata() == null ? new Document() : file.getMetadata();
        ObjectId owner = meta.getObjectId("ownerId");
        boolean allowed = switch (String.valueOf(meta.getString("ownerType"))) {
            case "PROTOCOL" -> Permissao.PROTOCOL_VIEW.allows(user) || partnerHasActiveJob(user,
                    eq("protocol.snapshot.files.fileId", fileId));
            case "DEMAND" -> Permissao.DEMAND_VIEW.allows(user) || partnerHasActiveJob(user, and(eq("_id", owner),
                    or(elemMatch("assignments", and(eq("organizationId", user.organizationId()), eq("endedAt", null),
                                    eq("files.fileId", fileId))),
                            elemMatch("evidence", and(eq("fileId", fileId), eq("organizationId", user.organizationId()))))));
            case "ORG" -> Permissao.NETWORK_VIEW.allows(user) || user.isPartnerOf(owner);
            default -> false;
        };
        if (!allowed) {
            audit.record(user, "FILE_DOWNLOAD_DENIED", "file", fileId, null);
            throw user.has(Perfil.PARTNER) ? ExcecaoApi.notFound("Arquivo") : ExcecaoApi.forbidden();
        }
        audit.record(user, "FILE_DOWNLOADED", "file", fileId,
                new Document("name", file.getFilename()).append("ownerType", meta.getString("ownerType")).append("ownerId", owner));
        return file;
    }

    private boolean partnerHasActiveJob(UsuarioAtual user, org.bson.conversions.Bson condition) {
        if (!user.has(Perfil.PARTNER) || user.organizationId() == null) return false;
        return db.demands.find(and(eq("assignedOrgId", user.organizationId()), in("status", PARTNER_CAN_DOWNLOAD), condition))
                .projection(new Document("_id", 1)).first() != null;
    }
}
