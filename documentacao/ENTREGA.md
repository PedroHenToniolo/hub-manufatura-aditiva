# Relatório de entrega

## Atualização de 23/11/2026: uma pasta por página

- **Nova organização do site**, a pedido do responsável pelo projeto: as pastas por tipo (`html/`, `css/`, `javascript/`, `imagens/`) deram lugar a `site/`, com uma pasta por página (`pagina-inicial`, `como-participar`, `cadastro`, `entrar`, `recuperar-senha`, `redefinir-senha`, `plataforma`) e a pasta `comum/` com o que todas usam (`base.css`, `api.js`, `interface.js`, `campos-impressora.js`, `marca.svg`). Cada pasta tem um `index.html`, que chama os arquivos dela pelo nome (`index.css`, `index.js`) e os comuns por `../comum/`. Os arquivos foram movidos com `git mv`, e o histórico de cada um continua ligado.
- **Endereços**: cada página abre pelo nome da pasta, com barra no fim: `/entrar/`, `/cadastro/`, `/plataforma/#/painel`. Sem a barra (`/entrar`), o servidor redireciona para a pasta, mantendo a consulta (`?next=...`). A página inicial também responde na raiz (`/`), pela única configuração em Java (`Aplicacao.java`). As rotas Java de 21/11, que serviam cada página e redirecionavam os endereços terminados em `.html`, foram retiradas: esses endereços antigos agora respondem 404. O link de redefinição de senha passou a `/redefinir-senha/#token=...`.
- **Scripts**: o antigo `paginas-autenticacao.js`, que atendia três páginas, virou um `index.js` em cada uma (`entrar`, `recuperar-senha`, `redefinir-senha`). `principal.js` virou `plataforma/index.js`, e as telas ficaram em `plataforma/telas/`.
- **Estilos**: o que só uma página usa saiu de `base.css` para o `index.css` dela (página inicial: destaque, perfis e quadro "A rede hoje"; como participar: chamada para o cadastro; plataforma: menu lateral, painéis, filtros, histórico e recomendação). O resto ficou em `comum/base.css`. Conferido por script que nenhuma regra se perdeu e que a ordem das regras que se sobrepõem continua a mesma. Cadastro, entrar e senha não têm estilo próprio, por isso não têm `index.css`.
- **Build e publicação**: `pom.xml` empacota `site/` como `/public`; `Dockerfile`, CI (`node --check` em `site/`) e `knip.json` (entrada `site/*/index.js`) acompanham.
- **Testes**: `PaginasApiTeste` reescrito, com 6 testes: toda pasta de `site/` abre pelo seu `index.html`, com cabeçalhos de segurança; o endereço sem barra redireciona mantendo a consulta; a raiz entrega a página inicial; página inexistente dá 404; todo arquivo citado nas páginas existe; todo `import` dos scripts existe e nada cita endereço terminado em `.html`.
- **Verificação**: `mvn clean package` com 163 testes passando, 0 falhas; cobertura de 88,3% das linhas (2.529 de 2.864) e 67,8% dos ramos. No navegador: página inicial em `/` com os estilos dela, como participar, cadastro, entrar e redefinir senha; login pela tela de entrada, com volta para `/plataforma/#/conta`; painel, lista e detalhe de demanda com a recomendação; página inicial e painel em 375 px.
- **Limite**: o redirecionamento do endereço sem barra é feito pelo servidor de arquivos do Jetty, com endereço absoluto. No Vercel, ele pode apontar para `http://` e passar por um redirecionamento a mais para `https://`. Os links do site já usam a barra final e não passam por isso.

## Atualização de 21/11/2026: endereços das páginas sem ".html"

- **Endereços novos**: as páginas abrem sem a extensão: `/como-participar`, `/cadastro`, `/entrar`, `/recuperar-senha`, `/redefinir-senha` e `/plataforma`. A inicial continua em `/`.
- **Endereços antigos**: `/entrar.html` e os outros redirecionam (301) para o endereço novo, com a mesma consulta (`?next=...`). Links de redefinição de senha enviados antes da mudança continuam funcionando, porque o navegador mantém o `#token=...` no redirecionamento. `/index.html` redireciona para `/`.
- **Como funciona**: o arquivo `java/hub/Aplicacao.java`, que já monta o servidor, registra uma rota para cada página da pasta `html/`. Uma página nova precisa entrar na lista `PAGINAS` desse arquivo; o teste `PaginasApiTeste` falha se a pasta e a lista não baterem. A página inicial também ganhou rota própria: deixada para os arquivos estáticos, `/` seria repassada internamente para `/index.html` e voltaria para `/` em laço.
- **Links**: páginas, scripts e o e-mail de redefinição de senha passaram a usar os endereços sem extensão. O mesmo teste confere que nenhum link de `html/` ou `javascript/` aponta para um arquivo `.html`.
- **README** reescrito, com um passo a passo do uso do site e a lista de endereços de cada página e tela.

## Atualização de 17/11/2026: pastas por tipo e nomes em português

- **Uma pasta por tipo na raiz**: `html/`, `css/`, `javascript/`, `imagens/`, `java/`, `api/`, `banco/`, `testes/` e `documentacao/`. A pasta `src/` deixou de existir. O `pom.xml` aponta o código para `java/` (com `api/` e `banco/` como fontes extras, pelo build-helper-maven-plugin), os testes para `testes/` e monta o site a partir das pastas do frontend; `Dockerfile`, CI e `knip.json` acompanham.
- **Endereços do site**: seguem as pastas. `/js/...` virou `/javascript/...`, `/img/marca.svg` virou `/imagens/marca.svg` e a área logada `/app.html` virou `/plataforma.html`. `/css/base.css` e as páginas públicas não mudaram. Links salvos para `/app.html` deixam de funcionar.
- **Pacotes Java**: `auth` → `autenticacao`, `orgs` → `parceiros`, `protocols` → `protocolos`, `demands` → `demandas`, `matching` → `recomendacao`, `reports` → `relatorios`, `admin` → `administracao`, `audit` → `auditoria`, `files` → `arquivos`, `common` → `comum`, `web` → `api` e `seed` → `banco` (que recebe também `Db`, antes em `common`).
- **Classes Java** (nome antigo → novo; as entradas anteriores deste relatório mantêm os nomes da época):

  | Antes | Agora | Antes | Agora |
  |---|---|---|---|
  | `App` | `Aplicacao` | `Config` | `Configuracao` |
  | `AdminService` | `ServicoAdministracao` | `Settings` | `Parametros` |
  | `Audit` | `Auditoria` | `AuthService` | `ServicoAutenticacao` |
  | `CurrentUser` | `UsuarioAtual` | `Mailer` | `EnviadorEmail` |
  | `PasswordHasher` | `GeradorHashSenha` | `Permission` | `Permissao` |
  | `Role` | `Perfil` | `ApiException` | `ExcecaoApi` |
  | `Body` | `CorpoRequisicao` | `Db` | `BancoDados` |
  | `FieldCipher` | `CifraCampo` | `Ids` | `Identificadores` |
  | `Page` | `Pagina` | `RateLimiter` | `LimitadorTaxa` |
  | `RequestContext` | `ContextoRequisicao` | `Time` | `Tempo` |
  | `DemandAction` | `AcaoDemanda` | `DemandRules` | `RegrasDemanda` |
  | `DemandService` | `ServicoDemandas` | `DemandStateMachine` | `MaquinaEstadosDemanda` |
  | `DemandStatus` | `StatusDemanda` | `DemandViews` | `VisoesDemanda` |
  | `DemandWorkflow` | `FluxoDemanda` | `InspectionRules` | `RegrasInspecao` |
  | `Priority` | `Prioridade` | `FileAccess` | `AcessoArquivo` |
  | `FileStore` | `ArmazenamentoArquivos` | `Matcher` | `Recomendador` |
  | `MatchingService` | `ServicoRecomendacao` | `Accreditation` | `Credenciamento` |
  | `Contacts` | `Contatos` | `NetworkService` | `ServicoRede` |
  | `PartnerGate` | `BloqueioParceiro` | `PartnerService` | `ServicoParceiros` |
  | `Precheck` | `PreVerificacao` | `ProtocolRules` | `RegrasProtocolo` |
  | `ProtocolService` | `ServicoProtocolos` | `ReportService` | `ServicoRelatorios` |
  | `DemoSeeder` | `DadosDemonstracao` | `ApiRoutes` | `RotasApi` |
  | `HttpSetup` | `ConfiguracaoHttp` | | |

  `Json`, `Plural` e `Web` mantiveram o nome. Métodos, campos, valores de enum, o JSON da API e as coleções do banco não mudaram.
- **Testes**: terminam em `Teste` (o Surefire foi configurado para esse padrão). Os de unidade seguem o nome da classe testada (`MatcherTest` → `RecomendadorTeste`); os de integração: `AccessControlApiTest` → `ControleAcessoApiTeste`, `AuthApiTest` → `AutenticacaoApiTeste`, `ContactEncryptionApiTest` → `CriptografiaContatosApiTeste`, `DemandFlowApiTest` → `FluxoDemandaApiTeste`, `PartnerFlowApiTest` → `FluxoParceiroApiTeste`, `RouteProtectionApiTest` → `ProtecaoRotasApiTeste`, e a base `ApiTestBase` → `BaseTesteApi`.
- **JavaScript**: `ui.js` → `interface.js`, `printer-fields.js` → `campos-impressora.js`, `app/main.js` → `plataforma/principal.js`; em `app/views/` (agora `plataforma/telas/`): `account` → `conta`, `admin` → `administracao`, `demands` → `demandas`, `demand-detail` → `detalhe-demanda`, `demand-actions` → `acoes-demanda`, `network` → `rede`, `partner` → `parceiro`, `protocols` → `protocolos`; em `public/` (agora `publico/`): `home` → `inicio`, `auth-pages` → `paginas-autenticacao`.
- **Documentação**: `docs/` → `documentacao/`, com `ARCHITECTURE` → `ARQUITETURA`, `DELIVERY` → `ENTREGA`, `OPERATIONS` → `OPERACAO`, `SPEC` → `ESPECIFICACAO` e `TRACEABILITY` → `RASTREABILIDADE`.
- **Não mudou**: pacote raiz `hub`, `hub-aacd.jar`, banco `hub_aacd`, rotas `/api/...` e o endereço <https://hub-manufatura-aditiva.vercel.app>.
- **Verificação**: `mvn test` com 157 testes passando, o mesmo número de antes da mudança; `mvn package` gera o `hub-aacd.jar` com `hub.Aplicacao` como classe principal; imports do JavaScript e links internos das páginas conferidos contra os arquivos empacotados; `node --check` sem erros. Não verificados nesta máquina: o build da imagem Docker (Docker parado) e o Knip (não instalado).

## Atualização de 16/11/2026: rodapé removido

- **Páginas públicas sem rodapé**: a linha com o nome, a descrição e as instituições saiu da página inicial, de "Como participar" e do cadastro de parceiro, a pedido do responsável pelo projeto. A regra de estilo `.footer` foi removida junto. O nome com a descrição continua na aba da página inicial.

## Atualização de 09/11/2026: cobertura dos testes medida

- **JaCoCo** (plugin do Maven, versão 0.8.12) entrou no `pom.xml`. O comando `mvn test` passa a gerar o relatório em `target/site/jacoco/index.html`.
- **Resultado**: 157 testes passando; 88,3% das linhas (2.527 de 2.862), 67,5% dos ramos e 90,5% dos métodos do backend.
- **Ponto fraco**: pacote `hub.admin`, com 49,5% das linhas. A criação de usuário, o cadastro e a edição de instituições e a gravação das configurações não têm teste.
- **Não medido**: o JavaScript das telas, que não tem teste automatizado.

## Atualização de 09/11/2026: o projeto passa a se chamar Elo3D

- **Nome**: "Elo3D", com a descrição "Central de controle de solicitações de próteses em 3D". Substitui "Hub de Manufatura Aditiva para Saúde".
- **No site**: o topo de todas as páginas mostra "Elo3D"; a aba da página inicial e o rodapé mostram o nome com a descrição; as demais abas ficam no formato "Entrar | Elo3D". Os textos que diziam "o Hub" passam a dizer "o Elo3D", e o assunto do e-mail de redefinição de senha também.
- **Na documentação**: títulos do README e da especificação, e as menções em OPERATIONS. As entradas antigas deste relatório mantêm o nome da época.
- **Não mudou**: nomes técnicos (pacote Java `hub`, `hub-aacd.jar`, banco `hub_aacd`, usuários `@demo.hub.local`) e o endereço <https://hub-manufatura-aditiva.vercel.app>. Trocar o endereço exige criar o domínio novo no Vercel e atualizar `PUBLIC_ORIGIN` junto, senão login e formulários são recusados.

## Atualização de 04/11/2026: Knip e limpeza de código sem uso

- **Knip configurado**: `package.json` só de desenvolvimento, `knip.json` com os quatro scripts carregados pelas páginas como entrada, e o servidor `@knip/mcp` registrado em `.mcp.json`. Resultado final: nenhuma dica de configuração e nenhum problema. `vercel.json` fixa o preset Container no Vercel.
- **Removido do JavaScript**: a exportação de `ApiError` e `api` (`api.js`) e de `LABELS`, `clearErrors` e `showErrors` (`ui.js`). Nenhum outro módulo importava esses nomes; o código continua, usado dentro do próprio arquivo.
- **Removido do Java**: método `CurrentUser.hasAny` e `Json.doc`, sem nenhuma chamada, e os imports que ficaram sem uso (`java.util.Arrays` em `DemandService`, `ReportService` e `CurrentUser`; `org.bson.Document` em `Json`).
- **Removido do CSS**: a classe `.grid-3`, que nenhuma página ou script usa.
- **Conferido e mantido**: todos os arquivos JS, páginas HTML, a imagem `img/marca.svg`, as variáveis CSS, as variáveis do `.env.example` e as dependências do `pom.xml` têm uso (`slf4j-simple` e `jackson-*` são carregadas pelo Javalin sem import direto). Classes `alert-*`, `badge-*` e `is-text` são montadas dinamicamente pelo JavaScript.

## Atualização de 04/11/2026: revisão dos textos

Revisão dos textos do site (páginas públicas, área logada e mensagens do servidor) para tirar repetições, jargão e frases vagas, sem mudar fatos nem acrescentar promessas.

- **Página inicial e "Como participar"**: apresentação diz o que o Hub faz e para quem; etapas com título e texto separados (cada título vira um subtítulo de verdade para leitores de tela); termos internos trocados por palavras do público ("requisitos configurados" virou "requisitos da AACD", "identificador interno" virou "código interno, sem dados pessoais do paciente", "proximidade e carga" virou "distância e carga de trabalho").
- **Entrada e senha**: o aviso de demonstração não cita mais README nem .env, e o botão de recuperação diz o que acontece de fato ("Registrar pedido"), já que o envio de e-mails ainda não está ativo.
- **Pré-verificação**: o aviso agora diz quem decide ("Quem decide é o administrador ou o responsável técnico da AACD"), mantendo "não é aprovação".
- **Concordância de número**: mensagens como "3 impressora(s) ativa(s)" ou "5 dia(s)" passaram a usar singular e plural corretos, no servidor e na tela (teste novo em `PluralTest`). Resultados de pré-verificação já gravados mantêm o texto antigo até a próxima atualização do cadastro.
- **Verificação**: 157 testes passando; páginas conferidas em computador (1440 px) e celular (390 px).

## Atualização de 04/11/2026: revisão de design

Revisão das páginas públicas e da área logada em computador (1440 px) e celular (390 px), com capturas antes e depois em banco de demonstração novo.

- **Corrigido (usabilidade)**: botão "Menu" aparecia no computador sem função; cartões lado a lado ficavam desalinhados e blocos empilhados encostavam uns nos outros; histórico da demanda com marcador duplo; campos com dica ficavam desalinhados no formulário (Município e UF, Tecnologia e Bico); no celular, os selos das tabelas esticavam na largura toda e o menu público quebrava em duas linhas; e-mails de demonstração partidos no meio da palavra; código da demanda quebrado em três linhas no painel; contraste do link "Pular para o conteúdo" ao passar o mouse (1,5:1).
- **Corrigido (aparência genérica)**: faixas coloridas à esquerda em alertas e etapas viraram contorno de 1 px e etapas numeradas num trilho; os quatro cartões iguais de "Participantes" viraram uma lista em duas colunas; "A rede hoje" virou um quadro de registro com números alinhados; títulos das páginas públicas numa escala com passos de pelo menos 25%, ritmo vertical entre seções, números tabulares, seleção de texto e caixas de marcação na cor da marca; contadores zerados nos painéis ficam em cinza para destacar o que pede ação.
- **Verificação**: 155 testes passando; telas conferidas de novo nos dois tamanhos.
- **Pendente**: fonte própria da marca (exige baixar e hospedar um arquivo de fonte, porque a política de segurança só aceita fontes do próprio site); ícones desenhados no lugar dos símbolos de texto dos selos.

## Atualização de 02/11/2026: verificação de segurança e contatos criptografados

- **Rotas da API**: novo teste percorre todas as rotas registradas e exige 401 sem sessão, fora 8 rotas públicas explícitas. Ele encontrou 4 rotas que validavam o pedido antes de conferir a sessão (troca de senha, ações da demanda, homologação de arquivo e decisão de credenciamento); corrigidas. No site publicado, rotas protegidas responderam 401 sem login.
- **Senhas**: hash PBKDF2-SHA256 com sal por usuário, conferido no banco e em teste novo; o token de sessão também é guardado só como hash.
- **Tentativas de login**: no site publicado, a 6ª tentativa errada seguida foi bloqueada (429).
- **RLS**: recurso do PostgreSQL, sem equivalente no MongoDB. O isolamento por organização é feito no servidor e coberto por `AccessControlApiTest`. No banco, o usuário do Atlas passou de `atlasAdmin` para `readWrite` só no banco `hub_aacd`; depois da troca, o site foi reiniciado e leu e gravou normalmente (índices na partida, auditoria de login).
- **Criptografia**: TLS na conexão e disco criptografado pelo Atlas. Telefone e nome do contato dos parceiros passam a ser criptografados pela aplicação com AES-256-GCM (ADR-009), com chave em `DATA_ENCRYPTION_KEY` e migração automática dos dados antigos. E-mail e nomes de usuário seguem legíveis, porque são usados no login e nas buscas.
- **Verificação**: 154 testes passando; no banco local, os 7 campos de contato antigos foram criptografados na inicialização e a tela da rede mostra o contato legível. No Atlas, o contato aparece como `enc:v1:...` depois do deploy.
- **Dados de demonstração duplicados**: no primeiro deploy, duas instâncias do Vercel criaram os dados ao mesmo tempo e ficou uma "AACD, unidade fictícia" a mais, sem usuários. Agora só a instância que grava a marca `demo-seed` cria os dados (`DemoSeederTest` reproduz duas partidas simultâneas; 155 testes passando). A cópia que sobrou no Atlas não é referenciada por nada no sistema e deve ser apagada pelo Data Explorer do Atlas.

## Atualização de 02/11/2026: preparação para o Vercel

- **Passo a passo** para publicar uma demonstração no Vercel (Container Runtime, a partir do `Dockerfile`) com o banco no MongoDB Atlas: [OPERACAO.md](OPERACAO.md#publicar-no-vercel-demonstração).
- **`TRUSTED_PROXY=*`**: o Vercel chega à aplicação por endereços internos variáveis e reescreve o `X-Forwarded-For` com o IP do visitante. Sem essa opção, todos os visitantes dividiriam o mesmo limite de tentativas, e cinco senhas erradas bloqueariam a conta para todos. Coberto por testes em `HttpSetupTest`; suíte completa com 139 testes passando.
- **Limite de envio**: no Vercel, `UPLOAD_MAX_MB=4`, porque a plataforma recusa requisições acima de 4,5 MB.
- **Demonstração publicada** em <https://hub-manufatura-aditiva.vercel.app>: Vercel (plano Hobby, Container Runtime) e banco no MongoDB Atlas (cluster gratuito, AWS `us-east-1`, projeto separado). Conferidos no navegador: build do `Dockerfile`, `/api/health`, página inicial com os dados fictícios recém-criados, verificação de origem no login (resposta 401 para credenciais inexistentes, não 403) e cabeçalhos HSTS e CSP. O login com a senha de demonstração fica para o responsável conferir, porque a senha só ele conhece.

## Atualização de 27/10/2026: cadastro, aprovação e revisão de textos

- **Regra decidida pelo responsável pelo projeto**: o administrador aprova o credenciamento dos parceiros, junto com o responsável técnico (SPEC A10).
- **Parceiro aguardando aprovação** entra na plataforma e mantém seus dados, mas não acessa trabalhos nem convida integrantes. O bloqueio é feito no servidor e a mensagem explica o motivo e o próximo passo.
- **Conta desativada** recebe aviso claro, mostrado só a quem informou a senha correta.
- **Campos privilegiados** (perfis, situação da conta, credenciamento) enviados no cadastro ou no perfil são ignorados. Tentativas de autoaprovação e de virar administrador recebem 403.
- **Textos** da interface, das mensagens da API e da documentação revisados, sem travessão e sem sinal de multiplicação. Volumes passaram a ser escritos como "X 220 mm, Y 220 mm, Z 250 mm".
- **Verificação**: 137 testes passando e fluxo completo testado no navegador (cadastro, conta pendente, aprovação pelo administrador, nova sessão do parceiro, chamadas diretas à API e conta desativada).

Situação em 27/10/2026. Repositório git local, branch `main`. **Nada foi publicado**: não há servidor de produção, domínio, repositório remoto nem serviço contratado. A aplicação roda apenas nesta máquina, com dados fictícios.

## 1. O que foi implementado

| Área | Entregue |
|---|---|
| Área pública | Início com números agregados da rede, "Como participar", cadastro de parceiro com pré-verificação imediata, entrar, recuperar e redefinir senha |
| Credenciamento | Pré-verificação automática (completude + requisitos configurados; requisito não configurado vira aviso, nunca valor inventado); pendência, aprovação, rejeição, suspensão e reativação com autor, data e justificativa; reenvio pelo parceiro; documentos de credenciamento |
| Rede | Impressoras (tecnologia, volume, materiais, situação), disponibilidade e prazo típico, localização (coordenadas ou centro do município), inventário com filtros e resumo de capacidade |
| Protocolos | Protocolos técnicos versionados; parâmetros sem valor ficam "pendente de definição" e impedem a homologação; versão homologada imutável; retirada de versões; arquivos por versão |
| Demandas | Rascunho → aberta com protocolo e arquivos homologados; referência interna de paciente (bloqueia formato de CPF); arquivos versionados com SHA-256 e homologação por versão; edição com diferenças no histórico |
| Correspondência | Filtros obrigatórios + ranking ponderado configurável (disponibilidade, prazo, proximidade, carga), explicação por critério, lista de excluídos com motivo, aviso quando não há candidatos; protocolo é o piso dos requisitos; declarado como "regras", não IA |
| Distribuição e produção | Atribuição com reserva atômica de impressora, aceite/recusa/devolução pelo parceiro, início, relatório de fabricação com confirmação de uso dos parâmetros, evidências, ocorrências, retrabalho em novo ciclo |
| Qualidade | Inspeção com checklist derivado do protocolo congelado; aprovação bloqueada sem evidência ou com item não conforme/pendente; retrabalho e reprovação com justificativa; conclusão bloqueada sem inspeção aprovada do ciclo atual e entrega registrada |
| Rastreabilidade | Histórico somente-acréscimo (quem, perfis, de/para, justificativa, arquivos com hash, protocolo e versão); atribuições, relatórios de produção e inspeções guardam as versões exatas; auditoria de ações relevantes, inclusive downloads |
| Painéis e relatórios | Painel AACD (pendências, capacidade, urgentes, prazos, por situação/prioridade), painel do parceiro, relatórios por período (volume, prazos, ciclo médio, recusas, resultados de inspeção por parceiro) |
| Administração | Usuários e perfis (acúmulo de perfis AACD/admin; parceiro exclusivo), convites e links de senha exibidos uma vez, instituições, configurações operacionais, consulta de auditoria |
| Segurança | Sessão por cookie HttpOnly/SameSite=Strict com token de 256 bits; PBKDF2 600 000 iterações; CSRF (cabeçalho + Origin); CSP sem inline; HSTS sob HTTPS; limite por IP (com proxy confiável) e por conta+IP sem enumeração; sessões e links revogados na troca/redefinição de senha; uploads com extensão, tamanho, cotas e hash; downloads autorizados por dono e auditados |

Linguagens: Java (backend) e HTML/CSS/JavaScript puro (frontend). Python não foi usado por não haver necessidade concreta. Banco: MongoDB (dados + GridFS).

## 2. O que foi verificado

| Verificação | Resultado |
|---|---|
| `mvn test` | **128 testes, 0 falhas, 0 ignorados** (unitários e integração HTTP contra MongoDB 8.0.4 real) |
| Fluxos no navegador (painel do app, 26–27/10) | Login com erro e sucesso; cadastro público com erro do servidor no campo; credenciamento até aprovação; criação de demanda (CPF recusado), duas versões de arquivo; recomendação explicada; atribuição; aceite; início; conclusão de fabricação (validação da confirmação); aprovação bloqueada sem evidência; upload de evidência; aprovação; retrabalho; entrega; conclusão; acesso negado por perfil; telas de administração e do parceiro sem erros de console; filtro "arquivos a homologar"; download com nome acentuado |
| Celular (375 px) | Sem rolagem horizontal em 9 telas; tabelas viram cartões; menu recolhível com `aria-expanded` |
| Teclado e foco | Primeiro Tab no link "Pular para o conteúdo" com contorno visível; foco volta ao título após navegar e após cada ação |
| Persistência | Demanda criada pela interface presente após reiniciar o servidor |
| Backup e restauração | `mongodump` → `mongorestore` em outro banco (155 documentos); aplicação iniciada sobre o banco restaurado; login, consulta e download de arquivo GridFS conferidos |
| Revisões independentes | Auditoria de segurança: 0 crítico, 0 alto, 2 médios, 6 baixos. Revisão de código: 0 crítico, 7 importantes. Destino de cada achado na seção 4 |

## 3. O que **não** foi verificado ou publicado

- **Publicação**: só a demonstração no Vercel, com dados fictícios (ver atualização de 02/11/2026). Uso real exige a lista de [OPERACAO.md](OPERACAO.md#implantação) e autorização da AACD.
- **Dockerfile**: build e execução conferidos no Vercel em 02/11/2026; não executado nesta máquina, porque o Docker não está instalado.
- **CI** (`.github/workflows/ci.yml`): escrito, mas o resultado no GitHub não foi conferido; ver a aba Actions.
- **Envio de e-mail**: **não implementado**. Recuperação de senha e convites funcionam por link gerado pelo administrador/gestor; em `APP_ENV=dev` as mensagens vão para `data/outbox/`.
- **Leitor de tela real** e medição automatizada de contraste (axe/Lighthouse) não foram executados; contraste foi calculado a partir dos tokens de cor e a estrutura foi conferida pela árvore de acessibilidade.
- **Carga e desempenho** sob volume real não foram medidos; há índices para as consultas existentes e paginação limitada a 100.
- **Várias instâncias**: limitador de tentativas e cache de configurações são em memória (uma instância).

## 4. Achados das revisões e destino

| Achado | Destino |
|---|---|
| Limitador de tentativas vira global atrás de proxy | Corrigido: `TRUSTED_PROXY` + último salto do `X-Forwarded-For` |
| Bloqueio de conta por terceiros, enumeração e corrida na contagem | Corrigido: falhas contadas por (e-mail, IP) em memória, resposta igual para e-mail inexistente |
| Sessões e links sobrevivem à troca de senha | Corrigido |
| Link de senha gerado por admin permite agir como o usuário | Mitigado: quem gerou o link fica registrado na auditoria do uso. **Pendente** de decisão: notificar o usuário quando houver e-mail |
| Convite de equipe sem prova de posse do e-mail | **Pendente** (depende de SMTP) |
| Mudança de impressora concorrente com reserva | Corrigido: capacidades congeladas enquanto reservada, atualização condicionada |
| Arquivos órfãos e uploads ilimitados | Corrigido: descarte em falha; cotas por demanda, ciclo e organização |
| HSTS ausente | Corrigido (quando `COOKIE_SECURE=true`) |
| Requisitos da demanda divergindo do protocolo congelado | Corrigido: protocolo é piso na correspondência |
| Edição bloqueada após retirada da versão do protocolo | Corrigido (API e formulário) |
| Períodos de relatório/auditoria em UTC | Corrigido: limites de dia em America/Sao_Paulo |
| Texto com acentuação corrompida | Corrigido (causado por edição via PowerShell) |
| Prazo removível de demanda aberta | Corrigido |
| Reserva não liberada em exceção | Corrigido |
| Índices faltando para ordenação e relatórios | Corrigido |
| Leituras repetidas de configurações | Corrigido (cache invalidado ao salvar) |
| Lista de situações duplicada; vocabulário de encerramento | Corrigido |
| Renomear parceiro não propagava | Corrigido |
| Rejeitar a partir de pendências | Mantido e documentado na SPEC |
| Detalhes de interface (botão para perfil sem permissão, link do painel, "atrasada" em trabalho encerrado, nome acentuado no download) | Corrigidos |

## 5. Pendências que dependem da AACD ou de decisão do projeto

1. **Critérios técnicos e clínicos**: tecnologias e materiais aceitos (biocompatibilidade), volume mínimo, parâmetros reais dos protocolos (infill, camada, ensaios). Hoje estão "não configurados" ou com valores fictícios `[DEMO]`.
2. **Ponto de entrega** real para o cálculo de proximidade (hoje: centro de São Paulo, rotulado como padrão).
3. **Retenção de dados**: prazos para demandas, histórico e auditoria; revisão jurídica/LGPD. Nenhuma conformidade é declarada.
4. **Servidor de e-mail** institucional (para recuperação de senha, convites e notificações).
5. **Hospedagem e operação** após o fim das disciplinas (proposta, p. 4).
6. **Busca textual** em grande volume: hoje regex escapado sem índice de texto.

## 6. Ambiente desta máquina

- Ferramentas portáteis em `.tools/` (fora do git): JDK 21 Temurin, Maven 3.9.9, MongoDB 8.0.4 e Database Tools 100.10.0. O MongoDB 8.3 instalado no Windows não inicia aqui (erro `0xC0000139`).
- Bancos locais: `hub_aacd` (configuração atual do `.env`), `hub_aacd_dev` (usado nos testes de navegador de 26/10, com os registros criados pela interface) e `hub_restore_check` (verificação de restauração; pode ser apagado).
- Para executar: [README.md](../README.md). Senha dos usuários `@demo.hub.local`: `DEMO_PASSWORD` do `.env`.
