# API REST

Base: `/api`. JSON em UTF-8. Datas de calendário como `AAAA-MM-DD`; instantes em ISO-8601 UTC. Identificadores são strings hexadecimais de 24 caracteres (`id`). O índice de rotas no código é [RotasApi.java](../api/hub/api/RotasApi.java).

## Convenções

**Autenticação.** `POST /api/auth/login` grava o cookie `hub_session` (HttpOnly, SameSite=Strict, `Secure` quando `COOKIE_SECURE=true`). Sem sessão válida: `401`.

**Proteção CSRF.** Todo `POST`/`PUT`/`DELETE` precisa do cabeçalho `X-Requested-With: hub`. Se o navegador enviar `Origin`, ele deve ser a origem da aplicação. Caso contrário: `403 CSRF`.

**Paginação.** Listagens aceitam `page` (desde 1) e `size` (padrão 20, máximo 100) e respondem:
```json
{ "items": [ ... ], "page": 1, "size": 20, "total": 57, "pages": 3 }
```

**Erros.** Sempre no formato:
```json
{ "error": { "code": "VALIDATION", "message": "Verifique os campos destacados.", "fields": { "contact.email": "E-mail inválido." }, "requestId": "a1b2c3d4" } }
```

| Status | `code` | Quando |
|---|---|---|
| 400 | `VALIDATION`, `BAD_REQUEST` | Campo ausente/inválido (nomes em `fields`, com caminho: `printers[0].name`), JSON inválido |
| 401 | `UNAUTHENTICATED`, `INVALID_CREDENTIALS` | Sem sessão ou credenciais inválidas |
| 403 | `FORBIDDEN`, `CSRF`, `ACCREDITATION_REQUIRED`, `ACCOUNT_DISABLED` | Perfil sem permissão; proteção CSRF; parceiro sem credenciamento aprovado tentando usar trabalhos ou convidar equipe (a mensagem explica o motivo e o próximo passo); conta desativada (só depois de a senha conferir) |
| 404 | `NOT_FOUND` | Inexistente. Também é a resposta quando um parceiro tenta acessar recurso de outra organização, para não revelar que ele existe |
| 409 | `CONFLICT` | Transição inválida para a situação atual, alteração concorrente ou registro duplicado |
| 413 | `TOO_LARGE` | Arquivo acima de `UPLOAD_MAX_MB` |
| 422 | `BUSINESS_RULE` | Pré-requisito não atendido. Lista em `fields.blockers` (uma linha por motivo) |
| 429 | `RATE_LIMITED` | Excesso de tentativas por IP, ou 5 falhas de login do mesmo e-mail a partir do mesmo IP em 15 min (resposta idêntica exista ou não a conta) |
| 500 | `INTERNAL` | Erro inesperado; informe o `requestId` (também no cabeçalho `X-Request-Id`) |

Perfis: **ADM** administrador, **EQ** equipe AACD, **RT** responsável técnico/clínico, **PAR** parceiro produtor (só a própria organização). Matriz completa em [ESPECIFICACAO.md §2](ESPECIFICACAO.md#2-perfis-e-matriz-de-permissões).

## Público e autenticação

| Método e rota | Quem | Corpo / parâmetros | Resposta |
|---|---|---|---|
| `GET /health` | todos | nenhum | `{status:"ok"}` (consulta o MongoDB) |
| `GET /public/catalog` | todos | nenhum | tecnologias, materiais, tipos de parceiro, municípios, extensões, `uploadMaxMb`, `demoMode` |
| `GET /public/overview` | todos | nenhum | números agregados da rede (sem dados clínicos) |
| `POST /public/partners` | todos (5/h por IP) | `{organization:{name, partnerType, description?, city, state, lat?, lng?}, contact:{name, email, phone?}, password, availability:{weeklyHours, leadTimeDays, notes?}, printers:[impressora], consent:true}` | `201 {organizationId, precheck}` |
| `POST /auth/login` | todos (limite por IP) | `{email, password}` | perfil (`/auth/me`) + cookie |
| `POST /auth/logout` | sessão | nenhum | `204` |
| `GET /auth/me` | sessão | nenhum | `{id, name, email, roles, organization, orgManager, permissions[], demoMode}` |
| `POST /auth/password/forgot` | todos | `{email}` | `202` (mesma resposta exista ou não a conta) |
| `POST /auth/password/reset` | todos | `{token, password}` | `204`; `422` se token inválido/expirado/usado |
| `POST /auth/password/change` | sessão | `{currentPassword, newPassword}` | `204` |

**Impressora** (`printers[]`, `/my/printers`): `{name, model?, technology, buildVolume:{x,y,z} (mm), materials[], nozzleMm?, status?: DISPONIVEL|MANUTENCAO|INATIVA, notes?}`. Tecnologia e materiais precisam estar no catálogo.

**Senha:** 10–128 caracteres, com letras e números ou símbolos.

## Parceiro: própria organização (PAR)

| Método e rota | Corpo | Observações |
|---|---|---|
| `GET /my/dashboard` | nenhum | credenciamento, pré-verificação, contagem de trabalhos e impressoras |
| `GET /my/organization` · `PUT /my/organization` | `{name, partnerType, description?, city, state, lat?, lng?, contact:{name,email,phone?}}` | recalcula a pré-verificação |
| `PUT /my/availability` | `{accepting, weeklyHours, leadTimeDays, notes?}` | |
| `POST /my/accreditation/resubmit` | `{note?}` | só com credenciamento `PENDENCIAS` |
| `POST /my/documents` | multipart: `file` (pdf/png/jpg/txt), `description?` | documentos de credenciamento |
| `GET/POST /my/printers` · `PUT/DELETE /my/printers/{id}` | impressora | impressora reservada não pode ser removida nem sair de `DISPONIVEL` |
| `GET /my/team` · `POST /my/team` · `DELETE /my/team/{id}` | `{name, email}` | só `orgManager`; o `POST` exige credenciamento aprovado e devolve `inviteLink` **uma única vez** (vale 72 h) |
| `GET /my/jobs?view=solicitacoes\|ativos\|historico` | nenhum | lista paginada na visão do parceiro; exige credenciamento aprovado ou suspenso (`403 ACCREDITATION_REQUIRED`) |

## Demandas

| Método e rota | Quem | Corpo | Observações |
|---|---|---|---|
| `GET /demands` | EQ, RT | `q, status, priority, overdue=true, pendingFiles=true, view=producao\|qualidade, page, size` | ordena por prioridade e prazo; encerradas por último; `pendingFiles` = rascunho/aberta com arquivo aguardando homologação |
| `GET /demands/options` | EQ, RT | nenhum | situações, prioridades, tipos de ocorrência, versões de protocolo homologadas |
| `POST /demands` | EQ | `{title, technicalDescription, quantity, priority, dueDate?, patientRef?, protocolId?, protocolVersion?, requirements:{technology?, materials[], minVolume?}, internalNotes?, responsibleUserId?}` | nasce `RASCUNHO`; `patientRef` só aceita identificador interno (rejeita formato de CPF) |
| `GET /demands/{id}` | EQ, RT, PAR | nenhum | AACD: completo + `allowedActions`, `openBlockers`/`assignBlockers`, `protocolUpdate`. PAR: projeção sem `patientRef`, notas internas e dados de outras organizações |
| `PUT /demands/{id}` | EQ | mesmo corpo do `POST` | só `RASCUNHO`/`ABERTA`; diferenças vão para o histórico |
| `POST /demands/{id}/files` | EQ | multipart: `file`, `name?` (nome lógico) | mesmo nome = nova versão; a anterior vira `SUBSTITUIDO`; nasce `PENDENTE` |
| `POST /demands/{id}/files/{fileId}/homologate` | RT | `{note?}` | |
| `GET /demands/{id}/matches` | EQ, RT | nenhum | só demandas `ABERTA`: `{note, criteria, weights, deliveryPoint, ranked[], excluded[], excludedTotal}` |
| `POST /demands/{id}/actions/{ACTION}` | conforme a ação | ver abaixo | transição da máquina de estados |
| `POST /demands/{id}/occurrences` | EQ, RT, PAR atual | `{type, description}` | `type`: ATRASO, FALHA_IMPRESSAO, FALTA_MATERIAL, EQUIPAMENTO, LOGISTICA, OUTRO |
| `POST /demands/{id}/evidence` | PAR (em produção), RT (aguardando inspeção) | multipart: `file`, `kind`=PRODUCAO\|INSPECAO, `description?` | |

### Ações (`/actions/{ACTION}`)

| Ação | Quem | Corpo |
|---|---|---|
| `OPEN` | EQ | nenhum |
| `ASSIGN` | EQ | `{printerId, note?}`; reserva a impressora de forma atômica |
| `WITHDRAW`, `REOPEN`, `CANCEL` | EQ | `{justification}` |
| `ACCEPT`, `START`, `RESTART` | PAR atribuído | `{justification?}` |
| `REFUSE`, `RETURN` | PAR atribuído | `{justification}` |
| `FINISH_PRODUCTION` | PAR atribuído | `{parametersFollowed:true, quantityProduced, materialLot?, notes?}` |
| `APPROVE`, `REWORK`, `REJECT` | RT | `{checklist:[{item, observed?, result: CONFORME\|NAO_CONFORME\|NAO_AVALIADO}], justification}` |
| `REGISTER_DELIVERY` | EQ | `{deliveredOn, destination, notes?}` |
| `COMPLETE` | EQ | nenhum |

Respostas: a demanda atualizada (na projeção do usuário). `409` se a ação não parte da situação atual ou houve alteração concorrente; `422` com `fields.blockers` se faltar pré-requisito (ex.: arquivo não homologado, checklist incompleto, sem evidência, sem entrega).

## Rede, credenciamento, protocolos, relatórios

| Método e rota | Quem | Corpo / parâmetros |
|---|---|---|
| `GET /dashboard` | EQ, RT | nenhum |
| `GET /reports?from&to` | ADM, EQ, RT | período (padrão: últimos 6 meses) |
| `GET /partners` | ADM, EQ, RT | `status, q, city, page` |
| `GET /partners/{id}` | ADM, EQ, RT | nenhum (a resposta inclui `allowedActions` de credenciamento) |
| `POST /partners/{id}/precheck` | ADM, EQ, RT | recalcula a pré-verificação |
| `POST /partners/{id}/accreditation/{ACTION}` | `PENDENCY`: ADM, EQ, RT; `APPROVE`, `REJECT`, `SUSPEND`, `REACTIVATE`: ADM, RT | `{justification}` |
| `GET /network/printers` | ADM, EQ, RT | `technology, material, status, accreditation, city, page` |
| `GET /protocols` · `GET /protocols/{id}` | EQ, RT | `q, page` |
| `POST /protocols` | RT | `{code, title, description?}` |
| `POST /protocols/{id}/versions` | RT | nova versão em rascunho copiando a última |
| `PUT /protocols/{id}/versions/{n}` | RT | `{requirements, parameters:[{name, value?, unit?, notes?}], notes?}` ; só em rascunho, e valor vazio vira `PENDENTE` |
| `POST /protocols/{id}/versions/{n}/files` · `DELETE .../files/{fileId}` | RT | multipart `file`; só em rascunho |
| `POST /protocols/{id}/versions/{n}/homologate` | RT | `{justification}`; exige todos os parâmetros definidos |
| `POST /protocols/{id}/versions/{n}/retire` | RT | `{justification}` |
| `GET /files/{id}` | conforme o dono do arquivo | download como anexo (`application/octet-stream`, `filename` ASCII + `filename*` UTF-8); auditado |

## Administração (ADM)

| Método e rota | Corpo / parâmetros |
|---|---|
| `GET /admin/users` · `POST /admin/users` | `q, role, page` · `{name, email, roles[], organizationId?, orgManager?, active?}` → devolve `inviteLink` uma vez |
| `PUT /admin/users/{id}` | `{name, roles[], organizationId?, orgManager?, active}`; encerra as sessões do usuário se os perfis mudarem ou se ele for desativado |
| `POST /admin/users/{id}/reset-link` | gera link de redefinição (30 min, uso único) |
| `GET/POST /admin/organizations` · `PUT /admin/organizations/{id}` | `{kind: AACD\|PARTNER, partnerType?, name, city, state}` |
| `GET/PUT /admin/settings` | catálogos, requisitos de pré-verificação, pesos e ponto de entrega da recomendação, extensões de upload |
| `GET /admin/audit` | `action, entityType, actor, from, to, page, size` |

Regra de perfis: `PARTNER` não pode ser combinado com perfis da AACD ou de administração e exige instituição parceira.
