package hub.orgs;

import hub.common.Db;
import hub.common.FieldCipher;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.List;
import java.util.regex.Pattern;

import static com.mongodb.client.model.Filters.*;

/**
 * Contato do parceiro (ADR-009): nome do responsável e telefone ficam criptografados no banco.
 * O e-mail fica legível porque é o login e precisa ser único e pesquisável.
 */
public final class Contacts {
    static final List<String> SEALED = List.of("name", "phone");

    private Contacts() {}

    static Document seal(FieldCipher cipher, String name, String email, String phone) {
        return new Document("name", cipher.encrypt("contact.name", name)).append("email", email)
                .append("phone", cipher.encrypt("contact.phone", phone));
    }

    /** Abre o contato para a resposta da API, alterando o documento recebido. */
    public static Document open(FieldCipher cipher, Document org) {
        Document contact = org == null ? null : org.get("contact", Document.class);
        if (contact != null) {
            for (String f : SEALED) contact.put(f, cipher.decrypt("contact." + f, contact.getString(f)));
        }
        return org;
    }

    /** Criptografa contatos gravados antes da criptografia. Pode rodar a cada inicialização. */
    public static int sealLegacy(Db db, FieldCipher cipher) {
        int sealed = 0;
        for (Document org : db.organizations.find(exists("contact")).projection(new Document("contact", 1))) {
            Document contact = org.get("contact", Document.class);
            if (contact == null) continue;
            ObjectId id = org.getObjectId("_id");
            for (String f : SEALED) {
                Object value = contact.get(f);
                if (value instanceof String plain && !FieldCipher.isSealed(plain)) {
                    sealed += (int) db.organizations.updateOne(and(eq("_id", id), eq("contact." + f, plain)),
                            new Document("$set", new Document("contact." + f, cipher.encrypt("contact." + f, plain)))).getModifiedCount();
                }
            }
        }
        return sealed;
    }

    /** Recusa iniciar com uma chave que não abre os contatos já criptografados, em vez de falhar a cada leitura. */
    public static void verifyKey(Db db, FieldCipher cipher) {
        Document org = db.organizations.find(regex("contact.name", "^" + Pattern.quote(FieldCipher.PREFIX))).first();
        if (org == null) return;
        try {
            cipher.decrypt("contact.name", org.get("contact", Document.class).getString("name"));
        } catch (IllegalStateException e) {
            throw new IllegalStateException("A DATA_ENCRYPTION_KEY configurada não abre os contatos já gravados. "
                    + "Use a mesma chave com que eles foram criptografados.", e);
        }
    }
}
