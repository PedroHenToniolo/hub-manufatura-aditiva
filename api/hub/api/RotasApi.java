package hub.api;

import com.mongodb.client.gridfs.model.GridFSFile;
import hub.Aplicacao;
import hub.administracao.Parametros;
import hub.arquivos.ArmazenamentoArquivos;
import hub.autenticacao.Perfil;
import hub.autenticacao.Permissao;
import hub.autenticacao.UsuarioAtual;
import hub.comum.ContextoRequisicao;
import hub.comum.CorpoRequisicao;
import hub.comum.ExcecaoApi;
import hub.comum.LimitadorTaxa;
import hub.demandas.AcaoDemanda;
import hub.demandas.Prioridade;
import hub.demandas.ServicoDemandas;
import hub.demandas.StatusDemanda;
import hub.parceiros.BloqueioParceiro;
import hub.parceiros.Credenciamento;
import io.javalin.Javalin;
import io.javalin.http.Context;
import io.javalin.http.Handler;
import org.bson.Document;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Map;

import static hub.api.Web.*;

/** Índice completo da API REST. Documentação: documentacao/API.md. */
public final class RotasApi {
    private RotasApi() {}

    public static void register(Javalin app, Aplicacao.Services s) {
        LimitadorTaxa authLimiter = new LimitadorTaxa(s.config().authRateLimit(), 5 * 60_000, Clock.systemUTC());
        LimitadorTaxa registerLimiter = new LimitadorTaxa(s.config().registerRateLimit(), 60 * 60_000, Clock.systemUTC());
        boolean secure = s.config().cookieSecure();
        int hours = s.config().sessionHours();

        // ---- Público e autenticação ---------------------------------------------------------
        app.get("/api/health", ctx -> {
            s.db().database.runCommand(new Document("ping", 1));
            json(ctx, Map.of("status", "ok"));
        });
        app.get("/api/public/catalog", ctx -> json(ctx, new Document("technologies", s.settings().technologies())
                .append("materials", s.settings().materials()).append("partnerTypes", Parametros.PARTNER_TYPES)
                .append("municipalities", Parametros.MUNICIPALITIES.keySet().stream().sorted().toList())
                .append("allowedExtensions", s.settings().allowedExtensions())
                .append("uploadMaxMb", s.config().uploadMaxBytes() / 1024 / 1024)
                .append("demoMode", s.config().seedDemo())));
        app.get("/api/public/overview", ctx -> json(ctx, s.reports().publicOverview()));
        app.post("/api/public/partners", ctx -> {
            registerLimiter.check("register:" + ContextoRequisicao.ip());
            created(ctx, s.partners().register(body(ctx)));
        });

        app.post("/api/auth/login", ctx -> {
            authLimiter.check("login:" + ContextoRequisicao.ip());
            CorpoRequisicao b = body(ctx);
            String email = b.email("email", true);
            String password = b.text("password", 1, 128);
            b.validate();
            var login = s.auth().login(email, password, ContextoRequisicao.ip());
            ConfiguracaoHttp.setSessionCookie(ctx, login.token(), secure, hours);
            json(ctx, me(s, login.user()));
        });
        app.post("/api/auth/logout", ctx -> {
            s.auth().logout(sessionToken(ctx), userOrNull(ctx));
            ConfiguracaoHttp.clearSessionCookie(ctx, secure);
            ctx.status(204);
        });
        app.get("/api/auth/me", ctx -> json(ctx, me(s, user(ctx))));
        app.post("/api/auth/password/forgot", ctx -> {
            authLimiter.check("forgot:" + ContextoRequisicao.ip());
            CorpoRequisicao b = body(ctx);
            String email = b.email("email", true);
            b.validate();
            s.auth().requestReset(email);
            ctx.status(202);
            json(ctx, Map.of("message", "Pedido registrado. O envio de e-mails ainda não está ativo, então o link pode não chegar. "
                    + "Se não receber, peça um link de redefinição ao administrador da plataforma."));
        });
        app.post("/api/auth/password/reset", ctx -> {
            authLimiter.check("reset:" + ContextoRequisicao.ip());
            CorpoRequisicao b = body(ctx);
            String token = b.text("token", 20, 100);
            String password = b.text("password", 1, 128);
            b.validate();
            s.auth().resetPassword(token, password);
            ctx.status(204);
        });
        app.post("/api/auth/password/change", ctx -> {
            UsuarioAtual u = user(ctx);
            CorpoRequisicao b = body(ctx);
            String current = b.text("currentPassword", 1, 128);
            String next = b.text("newPassword", 1, 128);
            b.validate();
            s.auth().changePassword(u, current, next, sessionToken(ctx));
            ctx.status(204);
        });

        // ---- Parceiro (própria organização) -------------------------------------------------
        app.get("/api/my/dashboard", ctx -> json(ctx, s.reports().partnerDashboard(user(ctx))));
        app.get("/api/my/organization", ctx -> json(ctx, s.partners().myOrganization(user(ctx))));
        app.put("/api/my/organization", ctx -> json(ctx, s.partners().updateOrganization(user(ctx), body(ctx))));
        app.put("/api/my/availability", ctx -> json(ctx, s.partners().updateAvailability(user(ctx), body(ctx))));
        app.post("/api/my/accreditation/resubmit", ctx -> json(ctx, s.partners().resubmit(user(ctx), body(ctx))));
        app.post("/api/my/documents", ctx -> created(ctx, s.partners().addDocument(user(ctx), upload(ctx), formField(ctx, "description", 300))));
        app.get("/api/my/printers", ctx -> json(ctx, s.partners().printers(user(ctx))));
        app.post("/api/my/printers", ctx -> created(ctx, s.partners().addPrinter(user(ctx), body(ctx))));
        app.put("/api/my/printers/{id}", ctx -> json(ctx, s.partners().updatePrinter(user(ctx), id(ctx, "id", "Impressora"), body(ctx))));
        app.delete("/api/my/printers/{id}", ctx -> {
            s.partners().deletePrinter(user(ctx), id(ctx, "id", "Impressora"));
            ctx.status(204);
        });
        app.get("/api/my/team", ctx -> json(ctx, s.partners().team(user(ctx))));
        app.post("/api/my/team", ctx -> created(ctx, s.partners().addTeamMember(user(ctx), body(ctx))));
        app.delete("/api/my/team/{id}", ctx -> {
            s.partners().deactivateTeamMember(user(ctx), id(ctx, "id", "Integrante"));
            ctx.status(204);
        });
        // Parceiro sem credenciamento aprovado não usa trabalhos: vale para a lista e para qualquer rota de demanda.
        Handler jobsGate = ctx -> {
            UsuarioAtual u = userOrNull(ctx);
            if (u != null) BloqueioParceiro.requireJobsAccess(s.db(), u);
        };
        app.before("/api/my/jobs", jobsGate);
        app.before("/api/demands/*", jobsGate);
        app.get("/api/my/jobs", ctx -> json(ctx, s.demands().partnerJobs(user(ctx), query(ctx, "view"), page(ctx))));

        // ---- Demandas (AACD; parceiro acessa as suas pelo mesmo detalhe) --------------------
        app.get("/api/demands", ctx -> json(ctx, s.demands().list(user(ctx), new ServicoDemandas.ListFilter(
                query(ctx, "q"), queryEnum(ctx, "status", StatusDemanda.class), queryEnum(ctx, "priority", Prioridade.class),
                "true".equals(query(ctx, "overdue")), "true".equals(query(ctx, "pendingFiles")), query(ctx, "view"), page(ctx)))));
        app.post("/api/demands", ctx -> created(ctx, s.demands().create(user(ctx), body(ctx))));
        app.get("/api/demands/options", ctx -> {
            Permissao.DEMAND_VIEW.require(user(ctx));
            json(ctx, new Document("statuses", Arrays.stream(StatusDemanda.values())
                    .map(st -> new Document("value", st.name()).append("label", st.label)).toList())
                    .append("priorities", Arrays.stream(Prioridade.values()).map(p -> new Document("value", p.name()).append("label", p.label)).toList())
                    .append("occurrenceTypes", ServicoDemandas.OCCURRENCE_TYPES)
                    .append("protocols", s.protocols().options(user(ctx))));
        });
        app.get("/api/demands/{id}", ctx -> json(ctx, s.demands().get(user(ctx), id(ctx, "id", "Demanda"))));
        app.put("/api/demands/{id}", ctx -> json(ctx, s.demands().update(user(ctx), id(ctx, "id", "Demanda"), body(ctx))));
        app.post("/api/demands/{id}/files", ctx -> created(ctx, s.demands().uploadFile(user(ctx), id(ctx, "id", "Demanda"),
                upload(ctx), formField(ctx, "name", 120))));
        app.post("/api/demands/{id}/files/{fileId}/homologate", ctx -> {
            UsuarioAtual u = user(ctx);
            CorpoRequisicao b = body(ctx);
            String note = b.optText("note", 1000);
            b.validate();
            json(ctx, s.demands().homologateFile(u, id(ctx, "id", "Demanda"), id(ctx, "fileId", "Arquivo"), note));
        });
        app.get("/api/demands/{id}/matches", ctx -> json(ctx, s.demands().matches(user(ctx), id(ctx, "id", "Demanda"))));
        app.post("/api/demands/{id}/actions/{action}", ctx -> {
            UsuarioAtual u = user(ctx);
            AcaoDemanda action = Arrays.stream(AcaoDemanda.values()).filter(a -> a.name().equals(ctx.pathParam("action")))
                    .findFirst().orElseThrow(() -> ExcecaoApi.notFound("Ação"));
            json(ctx, s.workflow().transition(u, id(ctx, "id", "Demanda"), action, body(ctx)));
        });
        app.post("/api/demands/{id}/occurrences", ctx -> created(ctx, s.demands().addOccurrence(user(ctx), id(ctx, "id", "Demanda"), body(ctx))));
        app.post("/api/demands/{id}/evidence", ctx -> created(ctx, s.demands().uploadEvidence(user(ctx), id(ctx, "id", "Demanda"),
                upload(ctx), formField(ctx, "kind", 20), formField(ctx, "description", 300))));

        // ---- Rede, credenciamento, protocolos, relatórios -----------------------------------
        app.get("/api/dashboard", ctx -> json(ctx, s.reports().aacdDashboard(user(ctx))));
        app.get("/api/reports", ctx -> json(ctx, s.reports().operational(user(ctx), queryDate(ctx, "from"), queryDate(ctx, "to"))));
        app.get("/api/partners", ctx -> json(ctx, s.network().listPartners(user(ctx),
                queryEnum(ctx, "status", Credenciamento.Status.class), query(ctx, "q"), query(ctx, "city"), page(ctx))));
        app.get("/api/partners/{id}", ctx -> json(ctx, s.network().partner(user(ctx), id(ctx, "id", "Parceiro"))));
        app.post("/api/partners/{id}/precheck", ctx -> json(ctx, s.network().recheck(user(ctx), id(ctx, "id", "Parceiro"))));
        app.post("/api/partners/{id}/accreditation/{action}", ctx -> {
            UsuarioAtual u = user(ctx);
            Credenciamento.Action action = Arrays.stream(Credenciamento.Action.values())
                    .filter(a -> a.name().equals(ctx.pathParam("action"))).findFirst().orElseThrow(() -> ExcecaoApi.notFound("Ação"));
            CorpoRequisicao b = body(ctx);
            String justification = b.text("justification", 5, 2000);
            b.validate();
            json(ctx, s.network().decide(u, id(ctx, "id", "Parceiro"), action, justification));
        });
        app.get("/api/network/printers", ctx -> json(ctx, s.network().inventory(user(ctx), query(ctx, "technology"),
                query(ctx, "material"), query(ctx, "status"), queryEnum(ctx, "accreditation", Credenciamento.Status.class),
                query(ctx, "city"), page(ctx))));

        app.get("/api/protocols", ctx -> json(ctx, s.protocols().list(user(ctx), query(ctx, "q"), page(ctx))));
        app.post("/api/protocols", ctx -> created(ctx, s.protocols().create(user(ctx), body(ctx))));
        app.get("/api/protocols/{id}", ctx -> json(ctx, s.protocols().get(user(ctx), id(ctx, "id", "Protocolo"))));
        app.post("/api/protocols/{id}/versions", ctx -> created(ctx, s.protocols().newVersion(user(ctx), id(ctx, "id", "Protocolo"))));
        app.put("/api/protocols/{id}/versions/{n}", ctx -> json(ctx, s.protocols().updateDraft(user(ctx), id(ctx, "id", "Protocolo"),
                versionNumber(ctx), body(ctx))));
        app.post("/api/protocols/{id}/versions/{n}/files", ctx -> created(ctx, s.protocols().addFile(user(ctx), id(ctx, "id", "Protocolo"),
                versionNumber(ctx), upload(ctx))));
        app.delete("/api/protocols/{id}/versions/{n}/files/{fileId}", ctx -> json(ctx, s.protocols().removeFile(user(ctx),
                id(ctx, "id", "Protocolo"), versionNumber(ctx), id(ctx, "fileId", "Arquivo"))));
        app.post("/api/protocols/{id}/versions/{n}/homologate", ctx -> json(ctx, s.protocols().homologate(user(ctx),
                id(ctx, "id", "Protocolo"), versionNumber(ctx), justification(ctx))));
        app.post("/api/protocols/{id}/versions/{n}/retire", ctx -> json(ctx, s.protocols().retire(user(ctx),
                id(ctx, "id", "Protocolo"), versionNumber(ctx), justification(ctx))));

        // ---- Arquivos -----------------------------------------------------------------------
        app.get("/api/files/{id}", ctx -> {
            GridFSFile file = s.fileAccess().authorize(user(ctx), id(ctx, "id", "Arquivo"));
            ctx.header("Content-Disposition", ArmazenamentoArquivos.contentDisposition(file.getFilename()));
            ctx.contentType("application/octet-stream");
            ctx.result(s.files().open(file.getObjectId()));
        });

        // ---- Administração ------------------------------------------------------------------
        app.get("/api/admin/users", ctx -> json(ctx, s.admin().users(user(ctx), query(ctx, "q"), queryEnum(ctx, "role", Perfil.class), page(ctx))));
        app.post("/api/admin/users", ctx -> created(ctx, s.admin().createUser(user(ctx), body(ctx))));
        app.put("/api/admin/users/{id}", ctx -> json(ctx, s.admin().updateUser(user(ctx), id(ctx, "id", "Usuário"), body(ctx))));
        app.post("/api/admin/users/{id}/reset-link", ctx -> json(ctx, s.admin().resetLink(user(ctx), id(ctx, "id", "Usuário"))));
        app.get("/api/admin/organizations", ctx -> json(ctx, s.admin().organizations(user(ctx), query(ctx, "q"), query(ctx, "kind"), page(ctx))));
        app.post("/api/admin/organizations", ctx -> created(ctx, s.admin().createOrganization(user(ctx), body(ctx))));
        app.put("/api/admin/organizations/{id}", ctx -> json(ctx, s.admin().updateOrganization(user(ctx), id(ctx, "id", "Instituição"), body(ctx))));
        app.get("/api/admin/settings", ctx -> {
            Permissao.SETTINGS_MANAGE.require(user(ctx));
            json(ctx, s.settings().get());
        });
        app.put("/api/admin/settings", ctx -> {
            UsuarioAtual admin = user(ctx);
            Permissao.SETTINGS_MANAGE.require(admin);
            Document updated = s.settings().update(body(ctx));
            s.audit().record(admin, "SETTINGS_UPDATED", "settings", null, null);
            json(ctx, updated);
        });
        app.get("/api/admin/audit", ctx -> {
            Permissao.AUDIT_VIEW.require(user(ctx));
            json(ctx, s.audit().list(query(ctx, "action"), query(ctx, "entityType"), query(ctx, "actor"),
                    queryDate(ctx, "from"), queryDate(ctx, "to"), page(ctx)));
        });
    }

    private static Document me(Aplicacao.Services s, UsuarioAtual u) {
        Document org = u.organizationId() == null ? null : s.db().organizations.find(new Document("_id", u.organizationId()))
                .projection(new Document("name", 1).append("kind", 1).append("accreditation.status", 1)).first();
        return new Document("id", u.id()).append("name", u.name()).append("email", u.email())
                .append("roles", u.roles().stream().map(Enum::name).sorted().toList())
                .append("roleLabels", u.roles().stream().map(r -> r.label).sorted().toList())
                .append("organization", org).append("orgManager", u.orgManager())
                .append("permissions", Arrays.stream(Permissao.values()).filter(p -> p.allows(u)).map(Enum::name).toList())
                .append("demoMode", s.config().seedDemo());
    }

    private static int versionNumber(Context ctx) {
        try {
            return Integer.parseInt(ctx.pathParam("n"));
        } catch (NumberFormatException e) {
            throw ExcecaoApi.notFound("Versão");
        }
    }

    private static String justification(Context ctx) {
        CorpoRequisicao b = body(ctx);
        String j = b.text("justification", 5, 2000);
        b.validate();
        return j;
    }

    private static LocalDate queryDate(Context ctx, String name) {
        String v = query(ctx, name);
        try {
            return v == null ? null : LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            throw ExcecaoApi.badRequest("Data inválida em " + name + " (use AAAA-MM-DD).");
        }
    }
}
