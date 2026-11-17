# Arquitetura e decisões

## Visão geral

Monólito modular em Java. Um único processo serve a API REST (`/api/...`) e os arquivos estáticos do frontend. O MongoDB é acessado somente pelo backend.

```
Navegador (HTML + CSS + JS puro)
        │  HTTPS, cookie de sessão HttpOnly, JSON
        ▼
Javalin (hub.Aplicacao)
  ├─ filtros: request-id, cabeçalhos de segurança, origem/CSRF, sessão, limites
  ├─ módulos: autenticacao · parceiros (credenciamento, impressoras, equipe) · protocolos
  │           demandas (estados, arquivos, inspeção) · recomendacao · relatorios · administracao
  │           auditoria · arquivos · api (rotas e filtros HTTP) · banco (MongoDB)
  └─ regras puras (sem I/O): MaquinaEstadosDemanda, Recomendador, PreVerificacao, AccessPolicy, Validation
        │
        ▼
MongoDB (coleções + GridFS para arquivos)
```

Cada módulo tem um *service* (regras + persistência) e um *routes* (HTTP → service). Regras de negócio que decidem algo (transições, correspondência, pré-verificação, permissões) são funções puras testadas por unidade; services são testados por integração com MongoDB real.

## Restrições de qualidade

| Dimensão | Contrato |
|---|---|
| Linguagens | Java (backend), HTML/CSS/JS (frontend). Sem frameworks de frontend, sem TypeScript. Python não usado (sem necessidade). |
| Banco | Somente MongoDB; consultas montadas com `Filters` a partir de valores já validados e tipados, nunca de objetos vindos do cliente. |
| Segurança | Autorização no servidor em todo endpoint; senha PBKDF2-HMAC-SHA256 (600 000 iterações); sessão opaca de 256 bits; CSP sem inline; upload com limite e lista de extensões. |
| Testes | Regras puras com TDD; fluxos ponta a ponta por HTTP contra MongoDB real, incluindo acesso indevido. `mvn test` precisa passar sem testes ignorados. |
| Acessibilidade | HTML semântico, rótulos em todos os campos, foco visível, situação sempre em texto, navegação por teclado, contraste AA. |
| Desempenho | Listagens paginadas (máx. 100 por página) com índices; projeções nas listas; sem consultas N+1 nas listagens. |

## Registro de decisões (ADRs)

### ADR-001: Javalin em vez de Spring Boot
**Contexto:** backend Java simples e modular, equipe acadêmica (2º semestre).
**Decisão:** Javalin 6 + driver oficial do MongoDB, sem ORM/ODM.
**Consequências:** menos mágica e dependências; segurança (sessão, CSRF, cabeçalhos) implementada explicitamente em poucos filtros, cobertos por testes. Troca para Spring é possível mantendo services.

### ADR-002: Sessão no servidor com cookie, não JWT
**Decisão:** token aleatório no cookie `hub_session` (HttpOnly, SameSite=Strict, Secure configurável); armazenado como SHA-256 em `sessions` com TTL.
**Motivo:** revogação imediata (logout, desativação de usuário), sem segredo de assinatura para gerenciar.
**CSRF:** SameSite=Strict + verificação de `Origin` + cabeçalho obrigatório `X-Requested-With: hub` em métodos que alteram estado.

### ADR-003: PBKDF2 do próprio JDK
**Decisão:** PBKDF2WithHmacSHA256 com 600 000 iterações (recomendação OWASP 2023), sal de 16 bytes, comparação em tempo constante. Iterações configuráveis (testes usam menos).
**Motivo:** algoritmo aprovado sem dependência adicional.

### ADR-004: Arquivos no GridFS
**Decisão:** binários no GridFS do mesmo banco, com SHA-256 calculado no upload e guardado nos registros que os referenciam.
**Motivo:** um único backup (`mongodump`) cobre dados e arquivos; o hash prova qual versão exata foi usada.

### ADR-005: Concorrência sem transações multi-documento
**Contexto:** MongoDB local roda como instância única (sem replica set → sem transações).
**Decisão:** transições usam `findOneAndUpdate` condicionado a `status` + `version`; reserva de impressora usa `findOneAndUpdate` com `reservedFor: null`. Se a transição falhar após reservar, a reserva é desfeita (compensação).
**Consequência:** sem dupla reserva; uma queda do processo entre os dois passos pode deixar uma reserva órfã, que é detectada e liberada pela verificação de consistência na inicialização. Qualquer exceção durante a transição também desfaz a reserva.

### ADR-006: Correspondência determinística
**Decisão:** filtros obrigatórios + soma ponderada de critérios normalizados (0–1), pesos em `settings`. Explicação gerada a partir dos mesmos números. Chamado de "recomendação por regras", não IA.

### ADR-007: Snapshot de protocolo e arquivos na demanda
**Decisão:** ao abrir a demanda, copia-se a versão homologada do protocolo (parâmetros, requisitos, arquivos com hash). Ao atribuir, registra-se a lista exata de arquivos/hash entregues ao parceiro.
**Motivo:** mudanças futuras no protocolo não afetam trabalhos existentes (requisito de qualidade).

### ADR-008: Frontend sem build
**Decisão:** módulos ES nativos, roteamento por hash, componentes como funções que criam elementos via DOM (`textContent`, nunca `innerHTML` com dados).
**Motivo:** nenhuma etapa de build, XSS mitigado por construção, CSP `script-src 'self'`.

### ADR-009: Contato do parceiro criptografado na aplicação
**Contexto:** o banco publicado aceita conexões de qualquer IP (o Vercel não oferece IP fixo) e fica protegido só pela senha do usuário do banco. O Atlas já criptografa o disco, mas quem tiver essa senha lê os documentos.
**Decisão:** `contact.name` e `contact.phone` das organizações são gravados com AES-256-GCM (`CifraCampo`, IV aleatório de 12 bytes, nome do campo como dado associado), no formato `enc:v1:<Base64>`. A chave vem de `DATA_ENCRYPTION_KEY`; sem ela a aplicação não inicia, e a chave de exemplo do `.env.example` é recusada em produção. Na inicialização, contatos antigos em texto são criptografados e uma chave que não abre os dados gravados impede a partida.
**Fora do escopo, de propósito:** `contact.email` e `users.email` (login, unicidade e busca) e os nomes de usuário e de organização (listas, buscas, ordenação e auditoria). O nome do responsável também existe em `users.name`, legível.
**Consequências:** perder a chave torna os contatos ilegíveis; troca de chave exige uma migração que ainda não existe; campos criptografados não podem ser pesquisados.
