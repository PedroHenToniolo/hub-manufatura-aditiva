package hub;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import hub.admin.AdminService;
import hub.admin.Settings;
import hub.audit.Audit;
import hub.auth.AuthService;
import hub.auth.Mailer;
import hub.auth.PasswordHasher;
import hub.auth.Role;
import hub.common.Db;
import hub.common.FieldCipher;
import hub.common.Json;
import hub.demands.DemandService;
import hub.demands.DemandWorkflow;
import hub.files.FileAccess;
import hub.files.FileStore;
import hub.matching.MatchingService;
import hub.orgs.Contacts;
import hub.orgs.NetworkService;
import hub.orgs.PartnerService;
import hub.protocols.ProtocolService;
import hub.reports.ReportService;
import hub.seed.DemoSeeder;
import hub.web.ApiRoutes;
import hub.web.HttpSetup;
import io.javalin.Javalin;
import io.javalin.config.SizeUnit;
import io.javalin.http.staticfiles.Location;
import io.javalin.json.JavalinJackson;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Date;
import java.util.List;

import static com.mongodb.client.model.Filters.eq;

public final class App {
    private static final Logger LOG = LoggerFactory.getLogger(App.class);

    public record Services(Config config, Db db, Audit audit, Settings settings, AuthService auth, FileStore files,
                           FileAccess fileAccess, PartnerService partners, NetworkService network,
                           ProtocolService protocols, MatchingService matching, DemandService demands,
                           DemandWorkflow workflow, ReportService reports, AdminService admin, FieldCipher cipher) {

        public static Services wire(Config config, Db db) {
            FieldCipher cipher = config.fieldCipher();
            Audit audit = new Audit(db);
            Settings settings = new Settings(db);
            Mailer mailer = new Mailer(config.isDev() ? config.outboxDir() : null);
            AuthService auth = new AuthService(db, new PasswordHasher(config.pbkdf2Iterations()), audit, mailer,
                    Duration.ofHours(config.sessionHours()), config.publicOrigin());
            FileStore files = new FileStore(db, config.uploadMaxBytes());
            ProtocolService protocols = new ProtocolService(db, settings, audit, files);
            MatchingService matching = new MatchingService(db, settings);
            DemandService demands = new DemandService(db, settings, audit, files, protocols, matching);
            return new Services(config, db, audit, settings, auth, files, new FileAccess(db, files, audit),
                    new PartnerService(db, settings, audit, auth, files, cipher), new NetworkService(db, settings, audit, cipher),
                    protocols, matching, demands, new DemandWorkflow(db, audit, demands, matching),
                    new ReportService(db), new AdminService(db, audit, auth), cipher);
        }
    }

    /** Prepara banco e servidor sem iniciar (os testes usam porta 0). */
    public static Javalin create(Services s) {
        s.db().ensureIndexes();
        Contacts.verifyKey(s.db(), s.cipher());
        int sealed = Contacts.sealLegacy(s.db(), s.cipher());
        if (sealed > 0) LOG.info("{} campo(s) de contato gravados antes da criptografia foram criptografados.", sealed);
        s.settings().get();
        bootstrapAdmin(s);
        if (s.config().seedDemo()) new DemoSeeder(s).seedIfEmpty();
        int released = s.workflow().releaseOrphanReservations();
        if (released > 0) LOG.warn("{} reserva(s) de impressora sem trabalho correspondente foram liberadas.", released);

        long maxMb = Math.max(1, s.config().uploadMaxBytes() / 1024 / 1024);
        Javalin app = Javalin.create(cfg -> {
            cfg.showJavalinBanner = false;
            cfg.jsonMapper(new JavalinJackson(Json.MAPPER, false));
            cfg.http.maxRequestSize = 1_000_000;
            cfg.http.generateEtags = true;
            cfg.jetty.multipartConfig.maxFileSize(maxMb, SizeUnit.MB);
            cfg.jetty.multipartConfig.maxTotalRequestSize(maxMb + 1, SizeUnit.MB);
            cfg.jetty.multipartConfig.maxInMemoryFileSize(1, SizeUnit.MB);
            cfg.staticFiles.add(sf -> {
                sf.hostedPath = "/";
                sf.directory = "/public";
                sf.location = Location.CLASSPATH;
                // Revalida a cada carga: módulos JS de versões diferentes não podem se misturar após atualização.
                sf.headers = new java.util.HashMap<>(HttpSetup.SECURITY_HEADERS);
                sf.headers.put("Cache-Control", "no-cache");
            });
        });
        HttpSetup.install(app, s.auth(), s.config().publicOrigin(), s.config().trustedProxy(), s.config().cookieSecure());
        ApiRoutes.register(app, s);
        return app;
    }

    /** Primeiro administrador em ambiente sem dados de demonstração (credenciais só por variável de ambiente). */
    static void bootstrapAdmin(Services s) {
        String email = s.config().bootstrapAdminEmail();
        String password = s.config().bootstrapAdminPassword();
        if (email == null || password == null || s.db().users.countDocuments(eq("roles", Role.ADMIN.name())) > 0) return;
        String violation = PasswordHasher.policyViolation(password);
        if (violation != null) throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD fraca: " + violation);
        s.db().users.insertOne(new Document("email", email.toLowerCase()).append("name", "Administrador")
                .append("passwordHash", s.auth().hash(password)).append("roles", List.of(Role.ADMIN.name()))
                .append("organizationId", null).append("orgManager", false).append("active", true)
                .append("createdAt", new Date()));
        LOG.info("Administrador inicial criado para {}.", email);
    }

    public static void main(String[] args) {
        Config config = Config.load();
        MongoClient client = MongoClients.create(config.mongoUri());
        Services services = Services.wire(config, new Db(client, config.mongoDb()));
        Javalin app = create(services).start(config.port());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            app.stop();
            client.close();
        }));
        LOG.info("Hub de Manufatura Aditiva em {} (ambiente: {}, banco: {}).", config.publicOrigin(), config.env(), config.mongoDb());
    }
}
