# Rastreabilidade: requisito → implementação → verificação

Legenda de verificação: **U** teste unitário, **I** teste de integração HTTP + MongoDB real, **N** verificado no navegador (26/10/2026, desktop 1024 px e celular 375 px), **D** documentado/revisado. Classes de teste em `src/test/java/hub`.

## Objetivos da plataforma

| Requisito | Implementação | Verificação |
|---|---|---|
| Registrar demandas da AACD | `DemandService.create/update`, tela Demandas (`demands.js`) | I `DemandFlowApiTest`; N criação de DEM-2026-0007 pela UI |
| Arquivos de fabricação homologados e versionados | `DemandService.uploadFile/homologateFile`, `DemandRules.fileBlockers` | U `DemandRulesTest`; I `versionedFilesMustBeHomologatedBeforeOpening`; N v1 → v2 "Substituído" |
| Cadastrar e credenciar parceiros | `PartnerService.register`, `NetworkService.decide`, `Accreditation` | U `AccreditationTest`; I `PartnerFlowApiTest.fullAccreditationCycle`; N cadastro público e aprovação pela UI |
| Pré-verificação automática ≠ aprovação | `Precheck` (AVISO para requisito não configurado), `Accreditation.authorize` bloqueia aprovação com FALHA | U `PrecheckTest`; I `approvalIsBlockedWhenPrecheckFails`; N aviso "não é aprovação" |
| Administrador aprova o credenciamento junto com o responsável técnico (SPEC A10) | `Permission.ACCREDITATION_DECIDE` e `NETWORK_VIEW` incluem `ADMIN`; página inicial do administrador nos cadastros pendentes | U `adminReviewsAndDecidesPartnerAccreditation`, `staffCannotApproveButAdminAndTechCan`; I `pendingPartnerIsToldWhyAndAdminApprovalPersistsAcrossSessions`; N aprovação pelo administrador e nova sessão do parceiro |
| Parceiro pendente recebe mensagem clara e não acessa áreas restritas | `PartnerGate` (trabalhos e convites), `Accreditation.restrictionMessage`, aviso no painel | U `onlyApprovedOrSuspendedOrganizationsWorkOnJobs`, `restrictionMessageTellsThePartnerWhatToDo`; I mesmo teste acima; N mensagem em Trabalhos e convite oculto |
| Usuário comum não se aprova nem ganha privilégios | campos privilegiados ignorados no cadastro e no perfil; rotas de decisão e de administração exigem permissão | I `privilegedFieldsSentByThePartnerAreIgnored`, `partnerCannotApproveItselfNorGainAdminRights`; N chamadas diretas à API pelo navegador |
| Conta desativada recebe aviso claro | `AuthService.login` informa a desativação só após a senha correta | I `deactivatedAccountGetsAClearMessageOnlyAfterTheRightPassword`; N login de conta desativada |
| Pendências, aprovação, rejeição, suspensão com autor/data/justificativa | `NetworkService.applyAccreditation` grava `decisions[]` + auditoria | I `fullAccreditationCycle` (3 decisões e autor); N histórico de decisões |
| Impressoras, materiais, localização, disponibilidade | `PartnerService` (impressoras, disponibilidade, localização por coordenadas ou centro do município) | I `partnerManagesPrintersAvailabilityAndTeam`; N impressora criada pela UI |
| Inventário da rede | `NetworkService.inventory` (agregação com `$lookup` e `$facet`) | I `networkInventoryShowsCapacityAcrossPartners`; N tela Inventário |
| Identificar produtores compatíveis | `Matcher` (filtros obrigatórios → ranking ponderado), `MatchingService` | U `MatcherTest` (12 casos); I `matchingExplainsRecommendationAndExclusions`; N recomendação com pontuação por critério |
| Explicar recomendação; tratar ausência de candidatos | `Matcher.Ranked.breakdown/mandatory`, `Excluded.reasons`; aviso na UI | U `emptyResultWhenNoCandidates`; N lista de não elegíveis com motivos |
| Não apresentar como IA | textos `MatchingService.NOTE`, SPEC A1 | I verifica a nota; N |
| Recomendação ≠ atribuição ≠ aceite | `ASSIGN` (equipe) → `AGUARDANDO_ACEITE` → `ACCEPT` (parceiro) | U `DemandStateMachineTest`; I ciclo completo; N |
| Não reservar a mesma capacidade duas vezes | reserva atômica `reservedFor` (`DemandWorkflow.assign`), liberação em recusa/cancelamento/aprovação, verificação de órfãs no início | I `sameCapacityCannotBeReservedTwice` (duas atribuições simultâneas), `cancellationRequiresJustificationAndReleasesPrinter` |
| Distribuir e acompanhar a produção | telas Produção e Qualidade, ocorrências, relatórios de produção, evidências | I ciclo completo; N aceite → início → conclusão de fabricação |
| Inspeções, aprovação, rejeição, retrabalho | `DemandWorkflow.inspect`, `InspectionRules` | U `InspectionRulesTest`; I aprovação bloqueada sem evidência e com item pendente, retrabalho e segundo ciclo; N bloqueio sem evidência, aprovação e retrabalho |
| Impedir conclusão aprovada com validação pendente | `DemandRules.completeBlockers` (inspeção aprovada do ciclo atual + entrega) | U `completionRequiresApprovedInspectionOfCurrentCycleAndDelivery`, `reworkAfterApprovalAttemptInvalidatesCompletion` |
| Máquina de estados com recusa, cancelamento, reprovação, retrabalho; sem alteração arbitrária | `DemandAction`, `DemandStateMachine`; não existe rota para mudar `status` diretamente; atualização condicionada a `status`+`version` | U `DemandStateMachineTest` (13 casos); I `409` para transição inválida |
| Rastreabilidade de responsáveis, arquivos e decisões | `history[]` somente-acréscimo (autor, perfis, de/para, justificativa, arquivos com SHA-256), `assignments[]`, `inspections[]`, auditoria | I verifica ações, recusa, hash de 64 caracteres e inspetor; N linha do tempo |
| Vincular trabalho à versão exata de arquivos e parâmetros | snapshot do protocolo na abertura (ADR-007) e lista de arquivos com hash na atribuição | I `laterProtocolChangesDoNotAlterExistingDemands` |
| Protocolos versionados; homologada é imutável; pendentes sem valores inventados | `ProtocolService`, `ProtocolRules` | U `ProtocolRulesTest`; I homologação bloqueada com parâmetro pendente e edição de versão homologada recusada |
| Relatórios operacionais | `ReportService.operational`, períodos no fuso de São Paulo (`Time`) | I `dashboardAndReportsAggregateOperationalData`; U `TimeTest`; N |
| Demanda aberta mantém prazo e versão de protocolo (mesmo retirada) | `DemandService.draftFields/protocolSelection` | I `openDemandKeepsItsDueDateAndItsProtocolEvenAfterRetirement` |
| Protocolo como piso dos requisitos | `DemandRules.effectiveRequirements` usado na abertura e na correspondência | U `protocolRequirementsAreAFloorTheDemandCannotRemove`, `demandMayAddRequirementsWhereTheProtocolIsSilent` |
| Painel AACD (situação, urgência, prazos, capacidade, pendências) | `ReportService.aacdDashboard` | I; N |

## Perfis e segurança

| Requisito | Implementação | Verificação |
|---|---|---|
| Rotas da API exigem sessão | `Web.user` em toda rota, conferido antes de validar corpo ou parâmetros; só 8 rotas públicas explícitas | I `everyNonPublicRouteRejectsAnonymousRequests` (percorre todas as rotas registradas), `protectedEndpointsRequireSession` |
| Autorização no servidor por perfil | `Permission` (matriz), checagens em cada service | U `PermissionTest`; I `AccessControlApiTest` |
| Por instituição e recurso (parceiro só vê o próprio) | `CurrentUser.isPartnerOf`, `DemandViews.requireVisible/forPartner`, `FileAccess` | I `partnerSeesOnlyItsOwnJobsWithoutPatientReference`, `partnerCannotDownloadFilesOfJobsNotAssignedToIt`, `partnerCannotEditAnotherOrganizationsPrinter`; N visão do parceiro sem `patientRef` |
| Acúmulo de perfis | `roles[]`; usuário `coordenacao` | U `accumulatedRolesCombinePermissions` |
| Sem cadastro público de pacientes; nada clínico em páginas públicas | só `patientRef` interno, validação contra formato de CPF; `/public/overview` só agregados | N CPF recusado; D SPEC §4 |
| Senha com hash apropriado | PBKDF2-HMAC-SHA256 600 000 iterações, sal por usuário (ADR-003); token de sessão guardado só como SHA-256 | U `PasswordHasherTest`; I `passwordsAreStoredOnlyAsSaltedHashes`, `sessionTokenIsStoredOnlyAsHash` |
| Dados de demonstração criados uma única vez | marca `demo-seed` com `_id` único em `settings` antes de criar os dados | I `DemoSeederTest.instancesStartingTogetherCreateTheDemoDataOnlyOnce` |
| Dados de contato criptografados | `contact.name` e `contact.phone` com AES-256-GCM (`FieldCipher`, `Contacts`), chave em `DATA_ENCRYPTION_KEY`, migração dos dados antigos na inicialização (ADR-009) | U `FieldCipherTest`, `ConfigTest`; I `ContactEncryptionApiTest`; N tela do parceiro lê o contato criptografado no banco local |
| Recuperação com token expirável | `reset_tokens` (SHA-256, TTL, uso único), link com token no fragmento | I `adminIssuedResetLinkWorksOnceAndEnforcesPolicy`, `forgotPasswordNeverRevealsWhetherTheEmailExists` |
| Proteção contra injeção NoSQL | `Body` só aceita tipos esperados; regex com `Pattern.quote`; ids validados | U `BodyTest.operatorObjectInPlaceOfStringIsRejected`; I `operatorInjectionInLoginIsRejectedAsValidationError`, `invalidIdentifiersAreNotFoundNotServerErrors` |
| Vulnerabilidades web (CSRF, XSS, clickjacking) | cabeçalho anti-CSRF + `Origin`, cookie SameSite=Strict, CSP sem inline, DOM sem `innerHTML` | I `stateChangingRequestWithoutCsrfHeaderIsRefused`, `securityHeadersArePresentOnApiAndStaticFiles` |
| Força bruta | bloqueio por (e-mail, IP) após 5 falhas em 15 min, sem revelar se o e-mail existe; limite por IP; IP real só via `TRUSTED_PROXY` (`*` no Vercel, que reescreve o cabeçalho) | I `accountLocksAfterRepeatedFailures`, `failedAttemptsOnOneAccountDoNotRevealWhetherItExists`; U `RateLimiterTest`, `HttpSetupTest` |
| Sessões após troca de senha | demais sessões e links pendentes revogados | I `changePasswordRequiresCurrentPasswordAndEndsOtherSessions` |
| Limites de upload/download | extensão permitida, `UPLOAD_MAX_MB`, cotas por demanda/ciclo/organização, SHA-256, descarte de arquivo se o registro falhar, download como anexo `octet-stream` com nome UTF-8, autorização por dono | I `uploadRejectsDisallowedExtensionAndOversizedFile`; U `FileStoreTest`; N download com nome acentuado |
| Capacidade reservada não muda | tecnologia, materiais, volume e situação congelados enquanto a impressora está reservada | I `reservedPrinterCapabilitiesAreFrozen` |
| Segredos fora do código e dos logs | `.env` (não versionado), `.env.example` sem segredos; logs sem corpo/token | D OPERATIONS |
| Auditoria | `Audit` em login, usuários, credenciamento, protocolos, transições, uploads, downloads | I `auditTrailRecordsDeniedAndSensitiveActions`; N tela Auditoria |
| Índices, paginação, consultas | `Db.ensureIndexes`, `Page` (máx. 100), projeções nas listas | I `listSupportsSearchFiltersAndPagination` |
| Tratamento consistente de erros | `HttpSetup` (formato único, `requestId`) | I códigos 400/401/403/404/409/413/422/429 exercitados |
| Minimização de dados, retenção e exclusão | SPEC §4, OPERATIONS "Retenção e exclusão" | D |
| Dados fictícios identificados | `DemoSeeder` (`[DEMO]`, `demo: true`), faixa de demonstração na UI | N |

## Interface

| Requisito | Implementação | Verificação |
|---|---|---|
| Estados de carregamento, vazio, erro, sucesso, acesso negado, validação | `ui.js` (`load`, `empty`, `errorState`, `toast`, `showErrors`), roteador | N login inválido, campos com erro do servidor, acesso negado, diálogos com bloqueios |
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
| Perfis acessam só o que lhes compete | `AccessControlApiTest`, `PermissionTest`; menus e "Acesso negado" no navegador |
| Parceiro cadastra capacidade e passa pelo credenciamento | `PartnerFlowApiTest`; cadastro público e aprovação no navegador |
| AACD cria demanda com arquivos versionados | `DemandFlowApiTest`; navegador |
| Candidatos compatíveis com explicação | `MatcherTest`, `matchingExplainsRecommendationAndExclusions`; navegador |
| Atribuição, aceite e acompanhamento | ciclo completo em teste e no navegador |
| Inspeção aprova ou envia para retrabalho | teste e navegador (aprovação e retrabalho) |
| Histórico rastreia responsáveis, arquivos e decisões | teste do ciclo completo; linha do tempo no navegador |
| Testes cobrem sucesso, falha e acesso indevido | 137 testes (`mvn test`) |
| Telas principais em desktop e celular | navegador interno, 1024 px e 375 px |
| Sem botões centrais sem ação nem integrações simuladas como reais | e-mail declarado como não configurado; Docker e CI marcados como não executados localmente |
