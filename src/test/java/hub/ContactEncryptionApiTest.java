package hub;

import hub.common.FieldCipher;
import hub.orgs.Contacts;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.mongodb.client.model.Filters.eq;
import static hub.PartnerFlowApiTest.printer;
import static hub.PartnerFlowApiTest.registration;
import static org.junit.jupiter.api.Assertions.*;

/** Telefone e nome do responsável ficam criptografados no banco e voltam legíveis só pela API autorizada. */
class ContactEncryptionApiTest extends ApiTestBase {

    private static Document contactInDb(ObjectId orgId) {
        return db.organizations.find(eq("_id", orgId)).first().get("contact", Document.class);
    }

    private static Session registerPartner(String email, String phone) {
        Map<String, Object> body = new HashMap<>(registration(email, List.of(printer("Impressora Contato"))));
        body.put("contact", Map.of("name", "Maria Contato Teste", "email", email, "phone", phone));
        assertEquals(201, new Session().post("/api/public/partners", body).status());
        Session partner = new Session();
        assertEquals(200, partner.post("/api/auth/login", Map.of("email", email, "password", "Senha-Teste-2026")).status());
        return partner;
    }

    @Test
    void contactIsEncryptedInTheDatabaseAndReadableThroughTheApi() {
        Session partner = registerPartner("contato.cifrado@teste.local", "(11) 98888-1234");
        String orgId = partner.get("/api/my/organization").json().path("id").asText();
        Document stored = contactInDb(new ObjectId(orgId));
        assertTrue(FieldCipher.isSealed(stored.getString("name")));
        assertTrue(FieldCipher.isSealed(stored.getString("phone")));
        assertFalse(stored.toJson().contains("98888") || stored.toJson().contains("Maria Contato"));
        assertEquals("contato.cifrado@teste.local", stored.getString("email"), "o e-mail é o login e fica pesquisável");

        assertEquals("(11) 98888-1234", partner.get("/api/my/organization").json().path("contact").path("phone").asText());
        Response aacd = login("equipe").get("/api/partners/" + orgId);
        assertEquals("Maria Contato Teste", aacd.json().path("contact").path("name").asText());
        assertEquals("(11) 98888-1234", aacd.json().path("contact").path("phone").asText());
    }

    @Test
    void editedContactStaysEncrypted() {
        Session partner = registerPartner("contato.editado@teste.local", "(11) 97777-0000");
        Map<String, Object> update = Map.of("name", "FabLab Teste Ribeirão", "partnerType", "FABLAB", "city", "Ribeirão Pires", "state", "SP",
                "contact", Map.of("name", "Novo Responsável", "email", "contato.editado@teste.local", "phone", "(11) 96666-5555"));
        Response r = partner.put("/api/my/organization", update);
        assertEquals(200, r.status(), r.body());
        assertEquals("(11) 96666-5555", r.json().path("contact").path("phone").asText());
        Document stored = contactInDb(new ObjectId(r.json().path("id").asText()));
        assertTrue(FieldCipher.isSealed(stored.getString("phone")));
        assertFalse(stored.toJson().contains("96666"));
    }

    @Test
    void contactsSavedBeforeEncryptionAreSealedOnStartup() {
        ObjectId orgId = new ObjectId();
        db.organizations.insertOne(new Document("_id", orgId).append("kind", "PARTNER").append("name", "Parceiro Antigo")
                .append("contact", new Document("name", "Nome Antigo").append("email", "antigo@teste.local").append("phone", "(11) 95555-4444")));
        FieldCipher cipher = FieldCipher.fromBase64(DATA_KEY);
        assertTrue(Contacts.sealLegacy(db, cipher) >= 1);
        Document stored = contactInDb(orgId);
        assertTrue(FieldCipher.isSealed(stored.getString("name")));
        assertEquals("(11) 95555-4444", cipher.decrypt("contact.phone", stored.getString("phone")));
        assertEquals(0, Contacts.sealLegacy(db, cipher), "rodar de novo não muda nada");
    }

    @Test
    void startupRefusesAKeyThatDoesNotOpenTheStoredContacts() {
        FieldCipher other = FieldCipher.fromBase64(java.util.Base64.getEncoder().encodeToString(new byte[32]));
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> Contacts.verifyKey(db, other));
        assertTrue(e.getMessage().contains("DATA_ENCRYPTION_KEY"));
        Contacts.verifyKey(db, FieldCipher.fromBase64(DATA_KEY));
    }
}
