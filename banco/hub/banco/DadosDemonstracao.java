package hub.banco;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Updates;
import hub.Aplicacao;
import hub.arquivos.ArmazenamentoArquivos;
import hub.autenticacao.GeradorHashSenha;
import hub.autenticacao.Perfil;
import hub.autenticacao.ServicoAutenticacao;
import hub.autenticacao.UsuarioAtual;
import hub.comum.CorpoRequisicao;
import hub.comum.Json;
import hub.demandas.AcaoDemanda;
import hub.parceiros.Credenciamento;
import hub.recomendacao.ServicoRecomendacao;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.mongodb.client.model.Filters.eq;

/**
 * Dados FICTÍCIOS de demonstração, criados pelos próprios serviços para que histórico e auditoria
 * sejam coerentes. Tudo recebe demo=true e o prefixo [DEMO]. Valores de parâmetros são fictícios
 * e não devem ser usados como referência clínica.
 */
public final class DadosDemonstracao {
    private static final Logger LOG = LoggerFactory.getLogger(DadosDemonstracao.class);
    public static final String DOMAIN = "@demo.hub.local";

    private final Aplicacao.Services s;

    public DadosDemonstracao(Aplicacao.Services s) { this.s = s; }

    public void seedIfEmpty() {
        if (s.db().users.countDocuments() > 0) return;
        String password = s.config().demoPassword();
        if (password == null || GeradorHashSenha.policyViolation(password) != null) {
            throw new IllegalStateException("SEED_DEMO=true exige DEMO_PASSWORD válida (10+ caracteres, letras e números/símbolos).");
        }
        if (!claim()) {
            LOG.info("Outra instância já criou ou está criando os dados de demonstração.");
            return;
        }
        LOG.info("Criando dados FICTÍCIOS de demonstração...");
        s.db().organizations.insertOne(new Document("kind", "AACD").append("name", "[DEMO] AACD, unidade fictícia")
                .append("city", "São Paulo").append("state", "SP").append("createdAt", new Date()));
        user("admin", "[DEMO] Ana Administradora", password, Perfil.ADMIN);
        UsuarioAtual staff = user("equipe", "[DEMO] Bruno Equipe AACD", password, Perfil.AACD_STAFF);
        UsuarioAtual tech = user("tecnico", "[DEMO] Carla Responsável Técnica", password, Perfil.AACD_TECH);
        user("coordenacao", "[DEMO] Diego Coordenação (equipe + técnico)", password, Perfil.AACD_STAFF, Perfil.AACD_TECH);

        ObjectId maua = partner("parceiro.maua", "[DEMO] FabLab Universitário Mauá", "FABLAB", "Mauá", 24, 5, password,
                printer("Prusa MK4 #1", "FDM", List.of("PLA", "PETG", "TPU"), 250, 210, 220),
                printer("Prusa MK4 #2", "FDM", List.of("PLA", "PETG", "TPU"), 250, 210, 220),
                printer("Prusa MK4 #3", "FDM", List.of("PLA", "PETG"), 250, 210, 220));
        ObjectId santoAndre = partner("parceiro.santoandre", "[DEMO] Laboratório Maker Santo André", "UNIVERSIDADE", "Santo André", 16, 7, password,
                printer("Ender 5 Plus", "FDM", List.of("PLA", "PETG"), 350, 350, 400),
                printer("Ender 3 V3", "FDM", List.of("PLA", "PETG"), 220, 220, 250),
                printer("Form 3", "SLA", List.of("RESINA"), 145, 145, 185));
        ObjectId sbc = partner("voluntario.sbc", "[DEMO] Voluntário São Bernardo", "VOLUNTARIO", "São Bernardo do Campo", 6, 12, password,
                printer("Ender 3", "FDM", List.of("PLA"), 220, 220, 250));
        partner("empresa.diadema", "[DEMO] Empresa Diadema Manufatura", "EMPRESA", "Diadema", 30, 4, password,
                printer("Bambu X1C", "FDM", List.of("PLA", "PETG", "ABS", "TPU"), 256, 256, 256));
        ObjectId saoCaetano = partner("fablab.saocaetano", "[DEMO] FabLab São Caetano", "FABLAB", "São Caetano do Sul", 20, 6, password,
                printer("Ultimaker S5", "FDM", List.of("PLA", "PETG", "PA12"), 330, 240, 300));

        String demoNote = "[DEMO] Decisão fictícia registrada para demonstração.";
        s.network().decide(tech, maua, Credenciamento.Action.APPROVE, demoNote);
        s.network().decide(tech, santoAndre, Credenciamento.Action.APPROVE, demoNote);
        s.network().decide(staff, sbc, Credenciamento.Action.PENDENCY,
                "[DEMO] Enviar ficha técnica da impressora e informar materiais adicionais, se houver.");
        s.network().decide(tech, saoCaetano, Credenciamento.Action.APPROVE, demoNote);
        s.network().decide(tech, saoCaetano, Credenciamento.Action.SUSPEND, "[DEMO] Suspensão fictícia: manutenção prolongada informada pelo parceiro.");

        ObjectId protocol = protocols(tech);
        demands(staff, tech, protocol);

        for (var collection : List.of(s.db().users, s.db().organizations, s.db().printers, s.db().protocols, s.db().demands)) {
            collection.updateMany(new Document(), Updates.set("demo", true));
        }
        LOG.info("Dados de demonstração criados. Usuários: admin, equipe, tecnico, coordenacao, parceiro.maua, "
                + "parceiro.santoandre, voluntario.sbc, empresa.diadema, fablab.saocaetano ({}); senha em DEMO_PASSWORD.", DOMAIN);
    }

    /**
     * Várias instâncias podem iniciar juntas com o banco vazio (no Vercel, por exemplo). Só a que gravar
     * esta marca cria os dados; o _id único garante que apenas uma consegue.
     */
    private boolean claim() {
        try {
            s.db().settings.insertOne(new Document("_id", "demo-seed").append("at", new Date()));
            return true;
        } catch (MongoWriteException e) {
            if (e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY) return false;
            throw e;
        }
    }

    private ObjectId protocols(UsuarioAtual tech) {
        Document p = s.protocols().create(tech, body("code", "PROT-DEMO-ENCAIXE",
                "title", "[DEMO] Encaixe para prótese de mão (fictício)",
                "description", "[DEMO] Protocolo fictício para demonstração. Os valores NÃO são referência clínica nem mecânica."));
        ObjectId id = p.getObjectId("_id");
        s.protocols().updateDraft(tech, id, 1, body(
                "requirements", Map.of("technology", "FDM", "materials", List.of("PETG"), "minVolume", Map.of("x", 120, "y", 80, "z", 60)),
                "parameters", List.of(
                        Map.of("name", "Preenchimento (infill) mínimo", "value", "[DEMO] 40", "unit", "%"),
                        Map.of("name", "Altura de camada", "value", "[DEMO] 0,2", "unit", "mm"),
                        Map.of("name", "Perímetros mínimos", "value", "[DEMO] 4", "unit", "un")),
                "notes", "[DEMO] Parâmetros fictícios."));
        s.protocols().addFile(tech, id, 1, stl("perfil-fatiamento-demo.3mf"));
        s.protocols().homologate(tech, id, 1, "[DEMO] Homologação fictícia para demonstração. Não use como referência.");
        s.protocols().newVersion(tech, id);
        s.protocols().updateDraft(tech, id, 2, body(
                "requirements", Map.of("technology", "FDM", "materials", List.of("PETG")),
                "parameters", List.of(
                        Map.of("name", "Preenchimento (infill) mínimo", "value", "[DEMO] 40", "unit", "%"),
                        Map.of("name", "Altura de camada", "value", "[DEMO] 0,2", "unit", "mm"),
                        Map.of("name", "Perímetros mínimos", "value", "[DEMO] 4", "unit", "un"),
                        Map.of("name", "Ensaio de flexão (carga mínima)", "unit", "N",
                                "notes", "Pendente de definição pela engenharia clínica da AACD.")),
                "notes", "[DEMO] Rascunho com parâmetro pendente. Ainda não pode ser homologado."));

        Document pending = s.protocols().create(tech, body("code", "PROT-DEMO-ORTESE",
                "title", "[DEMO] Componente de órtese com parâmetros pendentes",
                "description", "[DEMO] Exemplo de protocolo aguardando definição de critérios pelos responsáveis."));
        s.protocols().updateDraft(tech, pending.getObjectId("_id"), 1, body(
                "requirements", Map.of("materials", List.of()),
                "parameters", List.of(Map.of("name", "Material biocompatível aceito"), Map.of("name", "Preenchimento (infill) mínimo", "unit", "%"),
                        Map.of("name", "Limite de carga", "unit", "N"))));
        return id;
    }

    private void demands(UsuarioAtual staff, UsuarioAtual tech, ObjectId protocol) {
        LocalDate today = LocalDate.now(ServicoRecomendacao.ZONE);
        UsuarioAtual maua = partnerUser("parceiro.maua");
        UsuarioAtual santoAndre = partnerUser("parceiro.santoandre");
        ObjectId mauaP1 = printerId("Prusa MK4 #1"), mauaP2 = printerId("Prusa MK4 #2"), ender = printerId("Ender 5 Plus");

        ObjectId draft = demand(staff, protocol, "[DEMO] Encaixe de punho (em elaboração)", "MEDIA", today.plusDays(30), "PAC-DEMO-0001");
        s.demands().uploadFile(staff, draft, stl("encaixe-punho.stl"), "encaixe-punho.stl");

        ObjectId done = readyDemand(staff, tech, protocol, "[DEMO] Encaixe de mão adulto (concluído)", "ALTA", today.plusDays(3), "PAC-DEMO-0002");
        act(staff, done, AcaoDemanda.ASSIGN, "printerId", ender.toHexString(), "note", "[DEMO] Melhor candidato na recomendação.");
        act(santoAndre, done, AcaoDemanda.ACCEPT);
        act(santoAndre, done, AcaoDemanda.START);
        act(santoAndre, done, AcaoDemanda.FINISH_PRODUCTION, "parametersFollowed", true, "quantityProduced", 1, "materialLot", "[DEMO] LOTE-PETG-001");
        s.demands().uploadEvidence(tech, done, txt("relatorio-inspecao-demo.txt"), "INSPECAO", "[DEMO] Relatório fictício");
        act(tech, done, AcaoDemanda.APPROVE, "justification", "[DEMO] Todos os itens conferidos (inspeção fictícia).",
                "checklist", List.of(check("Preenchimento (infill) mínimo"), check("Altura de camada"), check("Perímetros mínimos"),
                        check("Inspeção visual e dimensional")));
        act(staff, done, AcaoDemanda.REGISTER_DELIVERY, "deliveredOn", today.toString(), "destination", "[DEMO] Oficina ortopédica (setor fictício)");
        act(staff, done, AcaoDemanda.COMPLETE);

        ObjectId open = readyDemand(staff, tech, protocol, "[DEMO] Encaixe de mão infantil", "URGENTE", today.plusDays(10), "PAC-DEMO-0003");
        s.demands().addOccurrence(staff, open, body("type", "OUTRO", "description", "[DEMO] Aguardando distribuição para a rede."));

        ObjectId waiting = readyDemand(staff, tech, protocol, "[DEMO] Adaptador de preensão", "MEDIA", today.plusDays(20), "PAC-DEMO-0004");
        act(staff, waiting, AcaoDemanda.ASSIGN, "printerId", mauaP1.toHexString());

        ObjectId producing = readyDemand(staff, tech, protocol, "[DEMO] Encaixe de antebraço", "ALTA", today.plusDays(12), "PAC-DEMO-0005");
        act(staff, producing, AcaoDemanda.ASSIGN, "printerId", ender.toHexString());
        act(santoAndre, producing, AcaoDemanda.ACCEPT);
        act(santoAndre, producing, AcaoDemanda.START);

        ObjectId inspection = readyDemand(staff, tech, protocol, "[DEMO] Dedo articulado (par)", "BAIXA", today.plusDays(25), "PAC-DEMO-0006");
        act(staff, inspection, AcaoDemanda.ASSIGN, "printerId", mauaP2.toHexString());
        act(maua, inspection, AcaoDemanda.ACCEPT);
        act(maua, inspection, AcaoDemanda.START);
        act(maua, inspection, AcaoDemanda.FINISH_PRODUCTION, "parametersFollowed", true, "quantityProduced", 2,
                "notes", "[DEMO] Produção fictícia concluída sem intercorrências.");
    }

    // ---- auxiliares ---------------------------------------------------------------------------

    private UsuarioAtual user(String login, String name, String password, Perfil... roles) {
        Document u = new Document("email", login + DOMAIN).append("name", name).append("passwordHash", s.auth().hash(password))
                .append("roles", java.util.Arrays.stream(roles).map(Enum::name).sorted().toList())
                .append("organizationId", null).append("orgManager", false).append("active", true)
                .append("createdAt", new Date());
        s.db().users.insertOne(u);
        return ServicoAutenticacao.toCurrentUser(u);
    }

    @SafeVarargs
    private ObjectId partner(String login, String name, String type, String city, int hours, int leadDays, String password,
                             Map<String, Object>... printers) {
        Document result = s.partners().register(body(
                "organization", Map.of("name", name, "partnerType", type, "city", city, "state", "SP",
                        "description", "[DEMO] Organização fictícia para demonstração."),
                "contact", Map.of("name", "[DEMO] Responsável " + name.replace("[DEMO] ", ""), "email", login + DOMAIN),
                "password", password,
                "availability", Map.of("weeklyHours", hours, "leadTimeDays", leadDays),
                "printers", List.of(printers),
                "consent", true));
        return result.getObjectId("organizationId");
    }

    private static Map<String, Object> printer(String name, String tech, List<String> materials, int x, int y, int z) {
        return Map.of("name", name, "model", "[DEMO] " + name, "technology", tech, "materials", materials,
                "buildVolume", Map.of("x", x, "y", y, "z", z));
    }

    private ObjectId demand(UsuarioAtual staff, ObjectId protocol, String title, String priority, LocalDate due, String patientRef) {
        Document d = s.demands().create(staff, body("title", title,
                "technicalDescription", "[DEMO] Descrição técnica fictícia: peça impressa conforme protocolo de demonstração.",
                "quantity", 1, "priority", priority, "dueDate", due.toString(), "patientRef", patientRef,
                "protocolId", protocol.toHexString(), "protocolVersion", 1,
                "internalNotes", "[DEMO] Nota interna fictícia."));
        return d.getObjectId("_id");
    }

    private ObjectId readyDemand(UsuarioAtual staff, UsuarioAtual tech, ObjectId protocol, String title, String priority, LocalDate due, String ref) {
        ObjectId id = demand(staff, protocol, title, priority, due, ref);
        Document withFile = s.demands().uploadFile(staff, id, stl("modelo-" + ref.toLowerCase() + ".stl"), "modelo-fatiado.stl");
        ObjectId fileId = withFile.getList("files", Document.class).get(0).getObjectId("fileId");
        s.demands().homologateFile(tech, id, fileId, "[DEMO] Homologação fictícia.");
        act(staff, id, AcaoDemanda.OPEN);
        return id;
    }

    private void act(UsuarioAtual user, ObjectId demand, AcaoDemanda action, Object... kv) {
        s.workflow().transition(user, demand, action, body(kv));
    }

    private UsuarioAtual partnerUser(String login) {
        return ServicoAutenticacao.toCurrentUser(s.db().users.find(eq("email", login + DOMAIN)).first());
    }

    private ObjectId printerId(String name) {
        return s.db().printers.find(eq("name", name)).first().getObjectId("_id");
    }

    private static Map<String, Object> check(String item) {
        return Map.of("item", item, "observed", "[DEMO] conforme", "result", "CONFORME");
    }

    private static ArmazenamentoArquivos.Incoming stl(String name) {
        return bytes(name, "solid demo\n  facet normal 0 0 1\n    outer loop\n      vertex 0 0 0\n      vertex 10 0 0\n"
                + "      vertex 0 10 0\n    endloop\n  endfacet\nendsolid demo\n; [DEMO] arquivo ficticio para demonstracao\n");
    }

    private static ArmazenamentoArquivos.Incoming txt(String name) {
        return bytes(name, "[DEMO] Relatorio de inspecao ficticio. Nao representa ensaio real.\n");
    }

    private static ArmazenamentoArquivos.Incoming bytes(String name, String content) {
        byte[] data = content.getBytes(StandardCharsets.UTF_8);
        return new ArmazenamentoArquivos.Incoming(name, data.length, new ByteArrayInputStream(data));
    }

    static CorpoRequisicao body(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) map.put((String) kv[i], kv[i + 1]);
        try {
            return CorpoRequisicao.parse(Json.MAPPER.writeValueAsString(map));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
