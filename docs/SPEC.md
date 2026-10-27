# Especificação — Hub de Manufatura Aditiva para Saúde (AACD × Instituto Mauá)

Documento vivo. Fonte de negócio: *IMT-AACD — Proposta* (9 páginas, "Proposta de Arquitetura Tecnológica e Operacional") e os requisitos do responsável pelo projeto. Este documento substitui o PRD, a matriz de permissões, os fluxos, o modelo de dados e os critérios de aceitação. A rastreabilidade requisito → código → verificação está em [TRACEABILITY.md](TRACEABILITY.md); a arquitetura e as decisões em [ARCHITECTURE.md](ARCHITECTURE.md).

## 1. Objetivo

Hub digital que conecta as demandas de próteses impressas em 3D da AACD à capacidade ociosa de FabLabs universitários, empresas e voluntários (com foco inicial na rede da União dos Reitores do Grande ABC — Santo André, São Bernardo, São Caetano, Diadema, Mauá, Ribeirão Pires e Rio Grande da Serra). O Instituto Mauá conduz desenvolvimento e pesquisa.

A plataforma **apoia** a operação e **registra decisões de profissionais**. Ela não define critérios clínicos, não certifica a segurança de uma prótese e não substitui a aprovação da AACD.

### O que a proposta pede (resumo)

| Proposta (página) | Tradução para o sistema |
|---|---|
| Demanda AACD: necessidades de próteses e arquivos fatiados homologados (p. 3) | Demandas com arquivos versionados e homologados por um responsável técnico |
| Capacidade de produção: microfábricas e FabLabs do Grande ABC (p. 3, 7) | Cadastro de parceiros, impressoras, materiais, localização e disponibilidade |
| Cadastro e homologação de terceiros: tipo de impressora, filamentos, disponibilidade (p. 4) | Credenciamento com pré-verificação automática + decisão humana |
| Matchmaking: direcionar ao laboratório mais apto e próximo (p. 4, 6) | Correspondência determinística com filtros obrigatórios, ranking configurável e explicação |
| Protocolo de homologação em 3 etapas (p. 8) | Pré-verificação (etapa 1), protocolos técnicos versionados e imutáveis (etapa 2), inspeção e validação pela AACD (etapa 3) |
| Rastreio do ciclo da prótese; banco não relacional (p. 6) | Máquina de estados com histórico imutável, MongoDB |
| LGPD e anonimização de pacientes (p. 4) | Só identificador interno de paciente; parceiros nunca o veem |
| Homologação clínica pela AACD e alinhamento com Anvisa (p. 9) | Decisões registradas com autor/data/justificativa; **nenhuma declaração de conformidade** |

### Ambiguidades e decisões tomadas

| # | Ambiguidade | Decisão |
|---|---|---|
| A1 | A proposta cita "matchmaking por IA" como enquadramento de PD&I (p. 4) | Implementado como regras determinísticas e testáveis. A interface chama de "recomendação por regras". IA fica como evolução futura, não anunciada. |
| A2 | "Credenciamento automático" (p. 8) | Automático é só a **pré-verificação** (completude e requisitos configurados). Aprovação, pendência, rejeição e suspensão são decisões humanas do responsável técnico. |
| A3 | Biocompatibilidade de filamentos, infill mínimo, diretrizes de fatiamento e limites mecânicos não têm valores na proposta | Parâmetros de protocolo nascem como **"pendente de definição"**. Uma versão de protocolo só é homologada quando o responsável técnico define todos os parâmetros. A lista de materiais aceitos começa vazia/pendente e é mantida pelo responsável técnico. Nenhum valor é apresentado como oficial. Dados de demonstração usam valores marcados como fictícios. |
| A4 | Onde ocorre a inspeção e o que é "entrega registrada" | O produtor conclui a fabricação e envia a peça; ela fica "aguardando inspeção" na AACD. Após aprovação, a equipe AACD registra a entrega ao setor clínico solicitante (sem dados do paciente) e conclui. |
| A5 | Envio de e-mail (recuperação de senha, convite de equipe) | Não há servidor de e-mail definido. Implementado: token expirável e de uso único; em `APP_ENV=dev` a mensagem é gravada em `data/outbox/`; em qualquer ambiente o administrador pode gerar um link de redefinição exibido uma única vez. **Envio SMTP não implementado** (pendência). |
| A6 | Financiamento (PRONAS, Lei do Bem), sustentação pós-disciplina, Anvisa | Fora do escopo do software. |
| A7 | Python | Não há necessidade concreta; não é usado. |
| A8 | Ponto de entrega para cálculo de proximidade | Configurável pelo administrador. O padrão é o centro de São Paulo, rotulado como padrão a ajustar; coordenadas dos municípios do Grande ABC são o centro aproximado e servem só para estimativa. |
| A9 | Inspeção física com evidências (fotos, medições) | Evidências são arquivos anexados ao ciclo de produção; aprovar exige ao menos uma evidência e todos os itens do checklist conformes. O conteúdo das evidências é avaliado pelo responsável técnico, não pelo sistema. |

## 2. Perfis e matriz de permissões

Perfis (um usuário pode acumular vários, atribuídos pelo administrador):

- `ADMIN` — Administrador.
- `AACD_STAFF` — Equipe AACD.
- `AACD_TECH` — Responsável técnico/clínico AACD.
- `PARTNER` — Parceiro produtor (sempre vinculado a uma organização parceira; `orgManager` habilita gerir a equipe).

Toda verificação acontece no servidor (`AccessPolicy`). Legenda: ✔ permitido, ◐ restrito à própria organização, — negado.

| Recurso / ação | ADMIN | AACD_STAFF | AACD_TECH | PARTNER |
|---|---|---|---|---|
| Usuários, instituições, perfis | ✔ | — | — | — |
| Configurações operacionais | ✔ | — | — | — |
| Auditoria (consulta) | ✔ | — | — | — |
| Relatórios operacionais (agregados) | ✔ | ✔ | ✔ | — |
| Dashboard AACD | — | ✔ | ✔ | — |
| Demandas: listar/ver (inclui ref. interna do paciente) | — | ✔ | ✔ | — |
| Demandas: criar/editar rascunho, enviar arquivos, abrir | — | ✔ | — | — |
| Arquivos de demanda: homologar versão | — | — | ✔ | — |
| Correspondência: ver candidatos e explicação | — | ✔ | ✔ | — |
| Atribuir / retirar atribuição | — | ✔ | — | — |
| Registrar entrega, concluir, cancelar, reabrir | — | ✔ | — | — |
| Ocorrências em demandas | — | ✔ | ✔ | ◐ (trabalhos da organização) |
| Inspeção e decisão de qualidade | — | — | ✔ | — |
| Protocolos: criar versões, enviar arquivos | — | — | ✔ | — |
| Protocolos: homologar / retirar versão | — | — | ✔ | — |
| Protocolos: consultar | — | ✔ | ✔ | ◐ (só a versão congelada nos seus trabalhos) |
| Parceiros e inventário da rede: consultar | — | ✔ | ✔ | — |
| Credenciamento: registrar pendência | — | ✔ | ✔ | — |
| Credenciamento: aprovar, rejeitar, suspender, reativar | — | — | ✔ | — |
| Própria organização: perfil, impressoras, disponibilidade | — | — | — | ◐ |
| Equipe da própria organização | — | — | — | ◐ (`orgManager`) |
| Solicitações recebidas: aceitar/recusar; iniciar; concluir fabricação; devolver | — | — | — | ◐ |
| Arquivos: download | — | ✔ | ✔ | ◐ (arquivos congelados dos seus trabalhos ativos) |

O administrador não acessa demandas por padrão (minimização). Se precisar, recebe também o perfil correspondente — e isso fica auditado.

Perfis da AACD e de administração podem ser acumulados (ex.: equipe + responsável técnico). O perfil `PARTNER` é exclusivo: não se combina com perfis da AACD nem de administração, para manter a segregação entre quem produz e quem distribui/valida, e exige vínculo com uma instituição parceira.

O responsável AACD de uma demanda é, por padrão, quem a criou (pode ser outro usuário ativo da equipe via API).

## 3. Fluxos

### 3.1 Credenciamento de parceiro

1. Cadastro público: organização (tipo: universidade, FabLab, empresa, voluntário), responsável (nome, e-mail, telefone opcional), município/UF, coordenadas opcionais, ≥1 impressora com tecnologia, volume de impressão e materiais, disponibilidade (horas/semana, prazo típico em dias). Cria a organização em `EM_ANALISE` e o usuário gestor.
2. **Pré-verificação automática** (executada no cadastro e a cada alteração de impressoras): completude e requisitos técnicos configurados (tecnologias aceitas, materiais aceitos, volume mínimo quando definido). Resultado exibido como "Pré-verificação automática — não é aprovação".
3. Equipe AACD/responsável técnico registra **pendências** (status `PENDENCIAS`); o parceiro corrige e reenvia (`EM_ANALISE`).
4. Responsável técnico decide: `APROVADO`, `REJEITADO`, `SUSPENSO` (e reativação). Toda decisão exige justificativa e guarda autor e data.

Estados: `EM_ANALISE → PENDENCIAS → EM_ANALISE`; `EM_ANALISE | PENDENCIAS → REJEITADO`; `EM_ANALISE → APROVADO`; `APROVADO → SUSPENSO → APROVADO`. Rejeitar a partir de `PENDENCIAS` é permitido para encerrar cadastros cujas pendências nunca são resolvidas. Aprovação é recusada se a pré-verificação, recalculada no momento da decisão, tiver falhas.

### 3.2 Protocolos e arquivos homologados

- Protocolo técnico: código, título, versões. Cada versão tem requisitos (tecnologia, materiais, volume mínimo), parâmetros (nome, valor, unidade, situação `DEFINIDO`/`PENDENTE`) e arquivos.
- Versão em `RASCUNHO` é editável. `HOMOLOGADA` é **imutável**; exige todos os parâmetros definidos. `RETIRADA` não pode ser usada em novas demandas.
- Alterar um protocolo = criar nova versão. Demandas guardam um **snapshot** da versão no momento da abertura; nada muda silenciosamente.
- Arquivos de demanda (ex.: fatiamento específico) têm versões. Cada versão nasce `PENDENTE` e é homologada pelo responsável técnico. Nova versão do mesmo arquivo marca a anterior como `SUBSTITUIDO`. Arquivos só mudam em `RASCUNHO`/`ABERTA`.

### 3.3 Máquina de estados da demanda

```
RASCUNHO ──abrir──▶ ABERTA ──atribuir──▶ AGUARDANDO_ACEITE ──aceitar──▶ ATRIBUIDA ──iniciar──▶ EM_PRODUCAO
                      ▲  ▲                     │ recusar / retirar          │ devolver              │ concluir fabricação
                      │  └─────────────────────┘◀───────────────────────────┘                       ▼
                      │                                                                      AGUARDANDO_INSPECAO
                      │ reabrir                                   ┌── retrabalho ──▶ RETRABALHO ──reiniciar──▶ EM_PRODUCAO
                   REPROVADA ◀── reprovar ── (inspeção) ──────────┤
                                                                  └── aprovar ──▶ APROVADA ──registrar entrega──▶ ENTREGA_REGISTRADA ──concluir──▶ CONCLUIDA
Qualquer estado não final ──cancelar──▶ CANCELADA          (finais: CONCLUIDA, CANCELADA)
```

| Transição | De → Para | Quem | Pré-requisitos | Evidência registrada |
|---|---|---|---|---|
| abrir | RASCUNHO → ABERTA | AACD_STAFF | campos obrigatórios; protocolo com versão `HOMOLOGADA`; ≥1 arquivo vigente e todos os vigentes homologados | snapshot do protocolo e dos arquivos |
| atribuir | ABERTA → AGUARDANDO_ACEITE | AACD_STAFF | candidato passa nos filtros obrigatórios **no momento**; impressora reservada atomicamente | recomendação (pontuação + explicação), versões exatas dos arquivos e do protocolo |
| retirar atribuição | AGUARDANDO_ACEITE → ABERTA | AACD_STAFF | justificativa | libera impressora |
| aceitar | AGUARDANDO_ACEITE → ATRIBUIDA | PARTNER da organização atribuída | — | autor e data do aceite |
| recusar | AGUARDANDO_ACEITE → ABERTA | PARTNER da organização atribuída | justificativa | libera impressora |
| devolver | ATRIBUIDA → ABERTA | PARTNER da organização | justificativa | libera impressora |
| iniciar | ATRIBUIDA → EM_PRODUCAO | PARTNER da organização | — | — |
| concluir fabricação | EM_PRODUCAO → AGUARDANDO_INSPECAO | PARTNER da organização | relatório de produção (impressora usada, lote/material, observações, confirmação de uso dos parâmetros congelados) | relatório e anexos opcionais |
| aprovar | AGUARDANDO_INSPECAO → APROVADA | AACD_TECH | inspeção com **todos** os itens do checklist `CONFORME`; ≥1 evidência (arquivo); justificativa | inspeção completa; libera impressora |
| retrabalho | AGUARDANDO_INSPECAO → RETRABALHO | AACD_TECH | inspeção com justificativa | inspeção |
| reiniciar | RETRABALHO → EM_PRODUCAO | PARTNER da organização | — | ciclo de produção incrementado |
| reprovar | AGUARDANDO_INSPECAO → REPROVADA | AACD_TECH | inspeção com justificativa | libera impressora |
| reabrir | REPROVADA → ABERTA | AACD_STAFF | justificativa | nova distribuição possível |
| registrar entrega | APROVADA → ENTREGA_REGISTRADA | AACD_STAFF | data, setor de destino | registro de entrega |
| concluir | ENTREGA_REGISTRADA → CONCLUIDA | AACD_STAFF | existe inspeção aprovada no ciclo atual e nenhuma validação pendente | — |
| cancelar | não final → CANCELADA | AACD_STAFF | justificativa | libera impressora |

Regras transversais:
- Transições são aplicadas com atualização condicional (`status` e `version` esperados). Duas ações simultâneas não passam ambas; a perdedora recebe 409.
- Toda transição grava no histórico: data, autor, perfil, de/para, justificativa e dados relevantes. Histórico é só acréscimo; não existe endpoint para editar situação diretamente.
- Ocorrências (atraso, falha de impressão, falta de material etc.) são registradas sem mudar situação.

### 3.4 Correspondência (recomendação ≠ atribuição ≠ aceite)

1. **Filtros obrigatórios** por par organização/impressora: credenciamento `APROVADO`; organização aceitando trabalhos; impressora `DISPONIVEL` e não reservada; tecnologia igual à exigida (quando exigida); impressora suporta todos os materiais exigidos; volume de impressão ≥ mínimo exigido (quando definido).
2. **Ordenação** por critérios com pesos configuráveis (padrão inicial, ajustável pelo administrador): disponibilidade (horas/semana), prazo (prazo típico do parceiro × dias até o vencimento), proximidade (distância ao ponto de entrega configurado; sem coordenadas = pontuação neutra e aviso), carga atual (trabalhos ativos da organização). Desempate: menor distância, nome, id — determinístico.
3. Resultado: lista ordenada com pontuação por critério e frases explicativas; lista de excluídos com o motivo; mensagem clara quando não há candidatos.
4. **Atribuição** é a escolha humana da equipe AACD (pode escolher qualquer candidato elegível, não só o primeiro); a reserva da impressora é atômica, impedindo a mesma capacidade em duas demandas. **Aceite** é do parceiro.

### 3.5 Qualidade

- Checklist da inspeção = parâmetros do snapshot do protocolo + itens fixos de verificação visual/dimensional definidos pelo inspetor; cada item: `CONFORME`, `NAO_CONFORME`, `NAO_AVALIADO`, com valor observado.
- Aprovação é bloqueada com qualquer item diferente de `CONFORME`, sem evidência ou sem justificativa.
- Conclusão é bloqueada sem inspeção aprovada no ciclo de produção atual.

## 4. Modelo de dados (MongoDB)

| Coleção | Conteúdo principal | Índices |
|---|---|---|
| `users` | email, name, passwordHash (PBKDF2), roles[], organizationId, orgManager, active, failedLogins, lockedUntil | `email` único; `organizationId` |
| `sessions` | _id = SHA-256 do token, userId, expiresAt | TTL em `expiresAt`; `userId` |
| `reset_tokens` | _id = SHA-256 do token, userId, purpose, expiresAt, usedAt | TTL em `expiresAt` |
| `organizations` | kind (AACD/PARTNER), partnerType, name, city, state, location{lat,lng}, contact{name,email,phone}, availability{accepting, weeklyHours, leadTimeDays, notes}, accreditation{status, precheck{ok, items[], at}, decisions[]}, demo | `kind+accreditation.status`; `name` |
| `printers` | organizationId, name, model, technology, buildVolume{x,y,z}, materials[], status, reservedFor, demo | `organizationId`; `status+technology`; `reservedFor` |
| `protocols` | code, title, versions[{number, status, requirements, parameters[], files[], createdBy, homologatedBy/At}] | `code` único |
| `demands` | code, patientRef, title, technicalDescription, quantity, priority, dueDate, requirements, protocol{id, code, version, snapshot}, files[], status, version, assignments[], productionCycle, productionReports[], inspections[], occurrences[], delivery, history[], demo | `code` único; `status+dueDate`; `priority`; `assignedOrgId+status`; `assignments.organizationId`; ordenação da lista `finalRank+priorityRank+dueDate+code`; datas de relatório (`createdAt`, `completedAt`, `inspections.at`, `assignments.endedAt`). A busca textual usa regex escapado (sem âncora, para achar "0003" em "DEM-2026-0003"); com volume grande, trocar por índice de texto |
| `audit_log` | at, actorId, actorEmail, action, entityType, entityId, details, ip | `at`; `entityType+entityId`; `actorId`; `actorEmail+at`; TTL a definir (ver OPERATIONS) |
| `settings` | documento único: tecnologias, materiais aceitos, requisitos de pré-verificação, pesos de correspondência, ponto de entrega, limites de upload, retenção | — |
| `counters` | sequência para códigos legíveis (`DEM-2026-0001`) | — |
| GridFS `files` | binário + metadata{kind, ownerType, ownerId, sha256, uploadedBy, contentType} | padrão GridFS + `metadata.ownerId` |

Dados pessoais armazenados: nome, e-mail e telefone (opcional) de usuários e responsáveis de parceiros. **Nenhum dado pessoal de paciente**: só `patientRef`, um identificador interno opaco definido pela AACD. Retenção e exclusão: [OPERATIONS.md](OPERATIONS.md#retenção-e-exclusão-de-dados).

## 5. Telas

Área pública (páginas estáticas): início, como participar, cadastro de parceiro, entrar, recuperar/redefinir senha.
Aplicação autenticada (`/app.html`, navegação por hash, menu conforme perfis):
- AACD: Painel, Demandas (lista + nova), Detalhe da demanda (requisitos, arquivos, correspondência e atribuição, produção, inspeção, entrega, histórico), Produção, Qualidade, Parceiros e credenciamento (lista + detalhe), Inventário da rede, Protocolos (lista + detalhe de versões), Relatórios.
- Parceiro: Painel, Organização e equipe, Impressoras, Disponibilidade, Trabalhos (solicitações, ativos, histórico) e Detalhe do trabalho.
- Administração: Usuários, Instituições, Configurações, Auditoria.

Correspondência e distribuição ficam dentro do detalhe da demanda (a ação existe só no contexto de uma demanda). Produção e Qualidade são listas filtradas que levam ao mesmo detalhe — sem telas duplicadas.

Todo componente de dados tem estados de carregamento, vazio, erro, sucesso e acesso negado; formulários validam no cliente (conveniência) e no servidor (autoridade).

## 6. Pilha, comandos e estrutura

- Java 21, Javalin 6 (HTTP), MongoDB Java Driver 5 (sync), Jackson, SLF4J simple. JUnit 5 nos testes. MongoDB 7+ (testado com 8.3 local).
- Frontend: HTML5, CSS e JavaScript (módulos ES) sem framework, servido pelo próprio backend.

```
mvn test                         # testes (requer MongoDB em MONGO_URI; usa banco hub_test_*)
mvn package -DskipTests          # gera target/hub-aacd.jar
java -jar target/hub-aacd.jar    # sobe em http://localhost:8080 (lê .env)
```

```
src/main/java/hub/...        backend por módulo (auth, orgs, protocols, demands, matching, reports, admin, files, audit, common)
src/main/resources/public/   frontend (HTML, CSS, JS)
src/test/java/hub/...        testes unitários (regras puras) e de integração (HTTP + MongoDB real)
docs/                        especificação, arquitetura/ADRs, API, operação, rastreabilidade
```

## 7. Limites (Boundaries)

- Sempre: validar no servidor; checar perfil + organização + recurso; registrar auditoria de ações relevantes; manter dados fictícios marcados como `[DEMO]`.
- Perguntar antes: publicar em produção, contratar serviços, usar dados reais, instalar ferramentas.
- Nunca: inventar critério clínico como oficial; declarar conformidade legal/clínica; expor `patientRef` a parceiros ou em páginas públicas; segredos no código ou em logs.

## 8. Critérios de aceitação

1. O ambiente sobe seguindo o README e os dados persistem no MongoDB (sobrevivem a reinício).
2. Cada perfil acessa só o que a matriz permite; tentativas indevidas retornam 401/403 e são testadas.
3. Um parceiro se cadastra, recebe pré-verificação automática, recebe pendência, corrige e é aprovado pelo responsável técnico.
4. A equipe AACD cria demanda com arquivos versionados; o responsável técnico homologa; a demanda abre com snapshot congelado.
5. A correspondência lista candidatos compatíveis com explicação, exclui os incompatíveis com motivo e trata ausência de candidatos.
6. Atribuição reserva a impressora; uma segunda atribuição da mesma impressora falha; o parceiro aceita ou recusa com justificativa.
7. Produção avança; inspeção aprova (com checklist completo e evidência) ou envia para retrabalho/reprovação; aprovação incompleta é bloqueada.
8. Entrega registrada e conclusão; conclusão sem inspeção aprovada é bloqueada.
9. Histórico mostra quem fez cada ação, com quais versões de arquivos e quais decisões.
10. Mudança posterior no protocolo não altera demandas existentes.
11. Telas principais funcionam em desktop e celular, com teclado e foco visível.
12. Nenhum botão central sem ação; nenhuma integração simulada apresentada como real.
