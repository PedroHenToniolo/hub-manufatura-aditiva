# Rastreabilidade: requisito → implementação → verificação

Legenda de verificação: **U** teste unitário, **I** teste de integração HTTP + MongoDB real, **N** verificado no navegador (26/10/2026, desktop 1024 px e celular 375 px), **D** documentado/revisado. Classes de teste em `testes/hub`.

## Objetivos da plataforma

| Requisito | Implementação | Verificação |
|---|---|---|
| Registrar demandas da AACD | `ServicoDemandas.create/update`, tela Demandas (`demandas.js`) | I `FluxoDemandaApiTeste`; N criação de DEM-2026-0007 pela UI |
| Arquivos de fabricação homologados e versionados | `ServicoDemandas.uploadFile/homologateFile`, `RegrasDemanda.fileBlockers` | U `RegrasDemandaTeste`; I `versionedFilesMustBeHomologatedBeforeOpening`; N v1 → v2 "Substituído" |
| Cadastrar e credenciar parceiros | `ServicoParceiros.register`, `ServicoRede.decide`, `Credenciamento` | U `CredenciamentoTeste`; I `FluxoParceiroApiTeste.fullAccreditationCycle`; N cadastro público e aprovação pela UI |
| Pré-verificação automática ≠ aprovação | `PreVerificacao` (AVISO para requisito não configurado), `Credenciamento.authorize` bloqueia aprovação com FALHA | U `PreVerificacaoTeste`; I `approvalIsBlockedWhenPrecheckFails`; N aviso "não é aprovação" |
| Administrador aprova o credenciamento junto com o responsável técnico (SPEC A10) | `Permissao.ACCREDITATION_DECIDE` e `NETWORK_VIEW` incluem `ADMIN`; página inicial do administrador nos cadastros pendentes | U `adminReviewsAndDecidesPartnerAccreditation`, `staffCannotApproveButAdminAndTechCan`; I `pendingPartnerIsToldWhyAndAdminApprovalPersistsAcrossSessions`; N aprovação pelo administrador e nova sessão do parceiro |
| Parceiro pendente recebe mensagem clara e não acessa áreas restritas | `BloqueioParceiro` (trabalhos e convites), `Credenciamento.restrictionMessage`, aviso no painel | U `onlyApprovedOrSuspendedOrganizationsWorkOnJobs`, `restrictionMessageTellsThePartnerWhatToDo`; I mesmo teste acima; N mensagem em Trabalhos e convite oculto |
| Usuário comum não se aprova nem ganha privilégios | campos privilegiados ignorados no cadastro e no perfil; rotas de decisão e de administração exigem permissão | I `privilegedFieldsSentByThePartnerAreIgnored`, `partnerCannotApproveItselfNorGainAdminRights`; N chamadas diretas à API pelo navegador |
| Conta desativada recebe aviso claro | `ServicoAutenticacao.login` informa a desativação só após a senha correta | I `deactivatedAccountGetsAClearMessageOnlyAfterTheRightPassword`; N login de conta desativada |
| Pendências, aprovação, rejeição, suspensão com autor/data/justificativa | `ServicoRede.applyAccreditation` grava `decisions[]` + auditoria | I `fullAccreditationCycle` (3 decisões e autor); N histórico de decisões |
| Impressoras, materiais, localização, disponibilidade | `ServicoParceiros` (impressoras, disponibilidade, localização por coordenadas ou centro do município) | I `partnerManagesPrintersAvailabilityAndTeam`; N impressora criada pela UI |
| Inventário da rede | `ServicoRede.inventory` (agregação com `$lookup` e `$facet`) | I `networkInventoryShowsCapacityAcrossPartners`; N tela Inventário |
| Identificar produtores compatíveis | `Recomendador` (filtros obrigatórios → ranking ponderado), `ServicoRecomendacao` | U `RecomendadorTeste` (12 casos); I `matchingExplainsRecommendationAndExclusions`; N recomendação com pontuação por critério |
| Explicar recomendação; tratar ausência de candidatos | `Recomendador.Ranked.breakdown/mandatory`, `Excluded.reasons`; aviso na UI | U `emptyResultWhenNoCandidates`; N lista de não elegíveis com motivos |
| Não apresentar como IA | textos `ServicoRecomendacao.NOTE`, SPEC A1 | I verifica a nota; N |
| Recomendação ≠ atribuição ≠ aceite | `ASSIGN` (equipe) → `AGUARDANDO_ACEITE` → `ACCEPT` (parceiro) | U `MaquinaEstadosDemandaTeste`; I ciclo completo; N |
| Não reservar a mesma capacidade duas vezes | reserva atômica `reservedFor` (`FluxoDemanda.assign`), liberação em recusa/cancelamento/aprovação, verificação de órfãs no início | I `sameCapacityCannotBeReservedTwice` (duas atribuições simultâneas), `cancellationRequiresJustificationAndReleasesPrinter` |
| Distribuir e acompanhar a produção | telas Produção e Qualidade, ocorrências, relatórios de produção, evidências | I ciclo completo; N aceite → início → conclusão de fabricação |
| Inspeções, aprovação, rejeição, retrabalho | `FluxoDemanda.inspect`, `RegrasInspecao` | U `RegrasInspecaoTeste`; I aprovação bloqueada sem evidência e com item pendente, retrabalho e segundo ciclo; N bloqueio sem evidência, aprovação e retrabalho |
| Impedir conclusão aprovada com validação pendente | `RegrasDemanda.completeBlockers` (inspeção aprovada do ciclo atual + entrega) | U `completionRequiresApprovedInspectionOfCurrentCycleAndDelivery`, `reworkAfterApprovalAttemptInvalidatesCompletion` |
| Máquina de estados com recusa, cancelamento, reprovação, retrabalho; sem alteração arbitrária | `AcaoDemanda`, `MaquinaEstadosDemanda`; não existe rota para mudar `status` diretamente; atualização condicionada a `status`+`version` | U `MaquinaEstadosDemandaTeste` (13 casos); I `409` para transição inválida |
| Rastreabilidade de responsáveis, arquivos e decisões | `history[]` somente-acréscimo (autor, perfis, de/para, justificativa, arquivos com SHA-256), `assignments[]`, `inspections[]`, auditoria | I verifica ações, recusa, hash de 64 caracteres e inspetor; N linha do tempo |
| Vincular trabalho à versão exata de arquivos e parâmetros | snapshot do protocolo na abertura (ADR-007) e lista de arquivos com hash na atribuição | I `laterProtocolChangesDoNotAlterExistingDemands` |
| Protocolos versionados; homologada é imutável; pendentes sem valores inventados | `ServicoProtocolos`, `RegrasProtocolo` | U `RegrasProtocoloTeste`; I homologação bloqueada com parâmetro pendente e edição de versão homologada recusada |
| Relatórios operacionais | `ServicoRelatorios.operational`, períodos no fuso de São Paulo (`Tempo`) | I `dashboardAndReportsAggregateOperationalData`; U `TempoTeste`; N |
| Demanda aberta mantém prazo e versão de protocolo (mesmo retirada) | `ServicoDemandas.draftFields/protocolSelection` | I `openDemandKeepsItsDueDateAndItsProtocolEvenAfterRetirement` |
| Protocolo como piso dos requisitos | `RegrasDemanda.effectiveRequirements` usado na abertura e na correspondência | U `protocolRequirementsAreAFloorTheDemandCannotRemove`, `demandMayAddRequirementsWhereTheProtocolIsSilent` |
| Painel AACD (situação, urgência, prazos, capacidade, pendências) | `ServicoRelatorios.aacdDashboard` | I; N |

## Perfis e segurança

| Requisito | Implementação | Verificação |
|---|---|---|
| Rotas da API exigem sessão | `Web.user` em toda rota, conferido antes de validar corpo ou parâmetros; só 8 rotas públicas explícitas | I `everyNonPublicRouteRejectsAnonymousRequests` (percorre todas as rotas registradas), `protectedEndpointsRequireSession` |
| Autorização no servidor por perfil | `Permissao` (matriz), checagens em cada service | U `PermissaoTeste`; I `ControleAcessoApiTeste` |
| Por instituição e recurso (parceiro só vê o próprio) | `UsuarioAtual.isPartnerOf`, `VisoesDemanda.requireVisible/forPartner`, `AcessoArquivo` | I `partnerSeesOnlyItsOwnJobsWithoutPatientReference`, `partnerCannotDownloadFilesOfJobsNotAssignedToIt`, `partnerCannotEditAnotherOrganizationsPrinter`; N visão do parceiro sem `patientRef` |
| Acúmulo de perfis | `roles[]`; usuário `coordenacao` | U `accumulatedRolesCombinePermissions` |
| Sem cadastro público de pacientes; nada clínico em páginas públicas | só `patientRef` interno, validação contra formato de CPF; `/public/overview` só agregados | N CPF recusado; D SPEC §4 |
| Senha com hash apropriado | PBKDF2-HMAC-SHA256 600 000 iterações, sal por usuário (ADR-003); token de sessão guardado só como SHA-256 | U `GeradorHashSenhaTeste`; I `passwordsAreStoredOnlyAsSaltedHashes`, `sessionTokenIsStoredOnlyAsHash` |
| Dados de demonstração criados uma única vez | marca `demo-seed` com `_id` único em `settings` antes de criar os dados | I `DadosDemonstracaoTeste.instancesStartingTogetherCreateTheDemoDataOnlyOnce` |
| Dados de contato criptografados | `contact.name` e `contact.phone` com AES-256-GCM (`CifraCampo`, `Contatos`), chave em `DATA_ENCRYPTION_KEY`, migração dos dados antigos na inicialização (ADR-009) | U `CifraCampoTeste`, `ConfiguracaoTeste`; I `CriptografiaContatosApiTeste`; N tela do parceiro lê o contato criptografado no banco local |
| Recuperação com token expirável | `reset_tokens` (SHA-256, TTL, uso único), link com token no fragmento | I `adminIssuedResetLinkWorksOnceAndEnforcesPolicy`, `forgotPasswordNeverRevealsWhetherTheEmailExists` |
| Proteção contra injeção NoSQL | `CorpoRequisicao` só aceita tipos esperados; regex com `Pattern.quote`; ids validados | U `CorpoRequisicaoTeste.operatorObjectInPlaceOfStringIsRejected`; I `operatorInjectionInLoginIsRejectedAsValidationError`, `invalidIdentifiersAreNotFoundNotServerErrors` |
| Vulnerabilidades web (CSRF, XSS, clickjacking) | cabeçalho anti-CSRF + `Origin`, cookie SameSite=Strict, CSP sem inline, DOM sem `innerHTML` | I `stateChangingRequestWithoutCsrfHeaderIsRefused`, `securityHeadersArePresentOnApiAndStaticFiles` |
| Força bruta | bloqueio por (e-mail, IP) após 5 falhas em 15 min, sem revelar se o e-mail existe; limite por IP; IP real só via `TRUSTED_PROXY` (`*` no Vercel, que reescreve o cabeçalho) | I `accountLocksAfterRepeatedFailures`, `failedAttemptsOnOneAccountDoNotRevealWhetherItExists`; U `LimitadorTaxaTeste`, `ConfiguracaoHttpTeste` |
| Sessões após troca de senha | demais sessões e links pendentes revogados | I `changePasswordRequiresCurrentPasswordAndEndsOtherSessions` |
| Limites de upload/download | extensão permitida, `UPLOAD_MAX_MB`, cotas por demanda/ciclo/organização, SHA-256, descarte de arquivo se o registro falhar, download como anexo `octet-stream` com nome UTF-8, autorização por dono | I `uploadRejectsDisallowedExtensionAndOversizedFile`; U `ArmazenamentoArquivosTeste`; N download com nome acentuado |
| Capacidade reservada não muda | tecnologia, materiais, volume e situação congelados enquanto a impressora está reservada | I `reservedPrinterCapabilitiesAreFrozen` |
| Segredos fora do código e dos logs | `.env` (não versionado), `.env.example` sem segredos; logs sem corpo/token | D OPERACAO.md |
| Auditoria | `Auditoria` em login, usuários, credenciamento, protocolos, transições, uploads, downloads | I `auditTrailRecordsDeniedAndSensitiveActions`; N tela Auditoria |
| Índices, paginação, consultas | `BancoDados.ensureIndexes`, `Pagina` (máx. 100), projeções nas listas | I `listSupportsSearchFiltersAndPagination` |
| Tratamento consistente de erros | `ConfiguracaoHttp` (formato único, `requestId`) | I códigos 400/401/403/404/409/413/422/429 exercitados |
| Minimização de dados, retenção e exclusão | SPEC §4, OPERACAO.md "Retenção e exclusão" | D |
| Dados fictícios identificados | `DadosDemonstracao` (`[DEMO]`, `demo: true`), faixa de demonstração na UI | N |

## Interface

| Requisito | Implementação | Verificação |
|---|---|---|
| Estados de carregamento, vazio, erro, sucesso, acesso negado, validação | `interface.js` (`load`, `empty`, `errorState`, `toast`, `showErrors`), roteador | N login inválido, campos com erro do servidor, acesso negado, diálogos com bloqueios |
| Teclado e foco visível | `:focus-visible`, link "Pular para o conteúdo", `<dialog>` modal, foco no título após navegação e após ações | N primeiro Tab no link de pular com contorno; foco no H1 |
| Situação por texto além de cor | `badge()` com texto + símbolo | N |
| Tabelas em telas pequenas | `table.responsive` vira cartões < 640 px | N 375 px sem rolagem horizontal em 8 telas |
| Confirmação de ações destrutivas | diálogos para cancelar, recusar, reprovar, remover, desativar | N |
| Português do Brasil | todos os textos | N |

## Critérios de conclusão (pedido)

| Critério | Evidência |
|---|---|
| Ambiente inicia seguindo o README | executado nesta máquina com `.tools/env.ps1`, `mvn package`, `java -jar` |
| Dados persistem no MongoDB | demanda criada na UI presente após reinício do servidor; backup/restauração conferidos |
| Perfis acessam só o que lhes compete | `ControleAcessoApiTeste`, `PermissaoTeste`; menus e "Acesso negado" no navegador |
| Parceiro cadastra capacidade e passa pelo credenciamento | `FluxoParceiroApiTeste`; cadastro público e aprovação no navegador |
| AACD cria demanda com arquivos versionados | `FluxoDemandaApiTeste`; navegador |
| Candidatos compatíveis com explicação | `RecomendadorTeste`, `matchingExplainsRecommendationAndExclusions`; navegador |
| Atribuição, aceite e acompanhamento | ciclo completo em teste e no navegador |
| Inspeção aprova ou envia para retrabalho | teste e navegador (aprovação e retrabalho) |
| Histórico rastreia responsáveis, arquivos e decisões | teste do ciclo completo; linha do tempo no navegador |
| Testes cobrem sucesso, falha e acesso indevido | 137 testes (`mvn test`) |
| Telas principais em desktop e celular | navegador interno, 1024 px e 375 px |
| Sem botões centrais sem ação nem integrações simuladas como reais | e-mail declarado como não configurado; Docker e CI marcados como não executados localmente |
