package hub;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import hub.administracao.Parametros;
import hub.administracao.ServicoAdministracao;
import hub.api.ConfiguracaoHttp;
import hub.api.RotasApi;
import hub.arquivos.AcessoArquivo;
import hub.arquivos.ArmazenamentoArquivos;
import hub.auditoria.Auditoria;
import hub.autenticacao.EnviadorEmail;
import hub.autenticacao.GeradorHashSenha;
import hub.autenticacao.Perfil;
import hub.autenticacao.ServicoAutenticacao;
import hub.banco.BancoDados;
import hub.banco.DadosDemonstracao;
import hub.comum.CifraCampo;
import hub.comum.Json;
import hub.demandas.FluxoDemanda;
import hub.demandas.ServicoDemandas;
import hub.parceiros.Contatos;
import hub.parceiros.ServicoParceiros;
import hub.parceiros.ServicoRede;
import hub.protocolos.ServicoProtocolos;
import hub.recomendacao.ServicoRecomendacao;
import hub.relatorios.ServicoRelatorios;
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

public final class Aplicacao {
    private static final Logger LOG = LoggerFactory.getLogger(Aplicacao.class);

    public record Services(Configuracao config, BancoDados db, Auditoria audit, Parametros settings, ServicoAutenticacao auth, ArmazenamentoArquivos files,
                           AcessoArquivo fileAccess, ServicoParceiros partners, ServicoRede network,
                           ServicoProtocolos protocols, ServicoRecomendacao matching, ServicoDemandas demands,
                           FluxoDemanda workflow, ServicoRelatorios reports, ServicoAdministracao admin, CifraCampo cipher) {

        public static Services wire(Configuracao config, BancoDados db) {
            CifraCampo cipher = config.fieldCipher();
            Auditoria audit = new Auditoria(db);
            Parametros settings = new Parametros(db);
            EnviadorEmail mailer = new EnviadorEmail(config.isDev() ? config.outboxDir() : null);
            ServicoAutenticacao auth = new ServicoAutenticacao(db, new GeradorHashSenha(config.pbkdf2Iterations()), audit, mailer,
                    Duration.ofHours(config.sessionHours()), config.publicOrigin());
            ArmazenamentoArquivos files = new ArmazenamentoArquivos(db, config.uploadMaxBytes());
            ServicoProtocolos protocols = new ServicoProtocolos(db, settings, audit, files);
            ServicoRecomendacao matching = new ServicoRecomendacao(db, settings);
            ServicoDemandas demands = new ServicoDemandas(db, settings, audit, files, protocols, matching);
            return new Services(config, db, audit, settings, auth, files, new AcessoArquivo(db, files, audit),
                    new ServicoParceiros(db, settings, audit, auth, files, cipher), new ServicoRede(db, settings, audit, cipher),
                    protocols, matching, demands, new FluxoDemanda(db, audit, demands, matching),
                    new ServicoRelatorios(db), new ServicoAdministracao(db, audit, auth), cipher);
        }
    }

    /** Prepara banco e servidor sem iniciar (os testes usam porta 0). */
    public static Javalin create(Services s) {
        s.db().ensureIndexes();
        Contatos.verifyKey(s.db(), s.cipher());
        int sealed = Contatos.sealLegacy(s.db(), s.cipher());
        if (sealed > 0) LOG.info("{} campo(s) de contato gravados antes da criptografia foram criptografados.", sealed);
        s.settings().get();
        bootstrapAdmin(s);
        if (s.config().seedDemo()) new DadosDemonstracao(s).seedIfEmpty();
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
            // Cada pasta de site/ é uma página com o seu index.html: /entrar/ entrega site/entrar/index.html.
            // A pasta da página inicial vem primeiro para também responder na raiz: "/" entrega site/pagina-inicial/index.html.
            for (String pasta : List.of("/public/pagina-inicial", "/public")) {
                cfg.staticFiles.add(sf -> {
                    sf.hostedPath = "/";
                    sf.directory = pasta;
                    sf.location = Location.CLASSPATH;
                    // Revalida a cada carga: módulos JS de versões diferentes não podem se misturar após atualização.
                    sf.headers = new java.util.HashMap<>(ConfiguracaoHttp.SECURITY_HEADERS);
                    sf.headers.put("Cache-Control", "no-cache");
                });
            }
        });
        ConfiguracaoHttp.install(app, s.auth(), s.config().publicOrigin(), s.config().trustedProxy(), s.config().cookieSecure());
        RotasApi.register(app, s);
        return app;
    }

    /** Primeiro administrador em ambiente sem dados de demonstração (credenciais só por variável de ambiente). */
    static void bootstrapAdmin(Services s) {
        String email = s.config().bootstrapAdminEmail();
        String password = s.config().bootstrapAdminPassword();
        if (email == null || password == null || s.db().users.countDocuments(eq("roles", Perfil.ADMIN.name())) > 0) return;
        String violation = GeradorHashSenha.policyViolation(password);
        if (violation != null) throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD fraca: " + violation);
        s.db().users.insertOne(new Document("email", email.toLowerCase()).append("name", "Administrador")
                .append("passwordHash", s.auth().hash(password)).append("roles", List.of(Perfil.ADMIN.name()))
                .append("organizationId", null).append("orgManager", false).append("active", true)
                .append("createdAt", new Date()));
        LOG.info("Administrador inicial criado para {}.", email);
    }

    public static void main(String[] args) {
        Configuracao config = Configuracao.load();
        MongoClient client = MongoClients.create(config.mongoUri());
        Services services = Services.wire(config, new BancoDados(client, config.mongoDb()));
        Javalin app = create(services).start(config.port());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            app.stop();
            client.close();
        }));
        LOG.info("Elo3D em {} (ambiente: {}, banco: {}).", config.publicOrigin(), config.env(), config.mongoDb());
    }
}
