# Operação, implantação, backup e dados

## Configuração

Todas as opções estão em [.env.example](../.env.example). A aplicação lê variáveis de ambiente e, como alternativa, um arquivo `.env` no diretório de execução (nunca versionado). Em produção, defina as variáveis no ambiente do servidor.

| Variável | Produção | Observação |
|---|---|---|
| `APP_ENV` | `prod` | Em `dev`, mensagens de e-mail vão para `OUTBOX_DIR` |
| `PUBLIC_ORIGIN` | `https://<domínio>` | Usado na verificação de origem (CSRF) e nos links de senha |
| `COOKIE_SECURE` | `true` | Exige HTTPS |
| `MONGO_URI` | com usuário/senha e TLS | Ex.: `mongodb://hub:<senha>@db:27017/hub_aacd?authSource=admin&tls=true` |
| `SEED_DEMO` | `false` | Dados fictícios só em desenvolvimento/demonstração |
| `BOOTSTRAP_ADMIN_EMAIL` / `_PASSWORD` | primeira execução | Cria o primeiro administrador se não houver nenhum; remova depois |
| `PBKDF2_ITERATIONS` | `600000` | Hashes antigos continuam válidos se o valor mudar |
| `UPLOAD_MAX_MB` | conforme necessidade | Limite por arquivo |
| `AUTH_RATE_LIMIT` | `10` | Tentativas de login/recuperação por IP a cada 5 min |
| `TRUSTED_PROXY` | IP do proxy HTTPS | Só conexões vindas dele têm o `X-Forwarded-For` aceito (último salto) |

## Implantação

Requisitos: Java 21, MongoDB 7 ou 8, proxy HTTPS (ex.: Nginx, Caddy) na frente da aplicação.

```bash
mvn -B package
java -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar target/hub-aacd.jar
```

Lista de verificação antes de publicar (pedir autorização antes de publicar ou contratar serviços):

- [ ] HTTPS no proxy; `COOKIE_SECURE=true`; `PUBLIC_ORIGIN` com o domínio final.
- [ ] MongoDB com autenticação, sem exposição pública, usuário com permissão só no banco do Hub.
- [ ] `SEED_DEMO=false` e banco sem dados `demo: true`.
- [ ] Administrador inicial criado por `BOOTSTRAP_ADMIN_*` e variáveis removidas em seguida.
- [ ] Rotina de backup agendada e uma restauração testada.
- [ ] Requisitos técnicos de credenciamento e ponto de entrega definidos pela AACD em Configurações.
- [ ] Revisão jurídica/LGPD e definição institucional de retenção (ver abaixo).
- [ ] Servidor de e-mail: **não implementado**. Até lá, links de senha e convites são gerados pelo administrador (ou pelo gestor do parceiro, no caso de convites para a equipe).

Atrás do proxy, defina `TRUSTED_PROXY` com o IP dele e configure o proxy para acrescentar o IP do cliente ao `X-Forwarded-For`; sem isso, todos os usuários compartilhariam o limite de tentativas do IP do proxy e a auditoria registraria só esse IP. Com `COOKIE_SECURE=true` a aplicação envia `Strict-Transport-Security`.

Falhas de login são contadas por (e-mail, IP): 5 falhas em 15 minutos bloqueiam só aquela combinação, sem impedir o dono da conta de entrar de outro lugar e sem revelar se o e-mail existe.

O limitador de tentativas, o contador de falhas e o cache de configurações ficam em memória e valem para **uma instância**. Para várias instâncias, mova-os para um armazenamento compartilhado.

## Observabilidade

- `GET /api/health` responde `{"status":"ok"}` depois de consultar o MongoDB. Use esse endereço no monitor de disponibilidade.
- Cada requisição da API gera uma linha de log: método, rota, status, duração e `req=<id>`. O mesmo id volta no cabeçalho `X-Request-Id` e nas mensagens de erro, para correlacionar relato do usuário e log.
- Erros inesperados são registrados com pilha e `requestId`; o usuário vê apenas o código.
- Corpos de requisição, senhas, tokens e conteúdo de arquivos não são registrados.
- A trilha de auditoria (`audit_log`, tela Administração → Auditoria) registra login, falhas de login, alterações de usuários, credenciamento, protocolos, transições de demandas, uploads e downloads.
- Na inicialização, reservas de impressora sem trabalho correspondente são liberadas e registradas em log (ver ADR-005).

## Backup e restauração

Ferramentas: [MongoDB Database Tools](https://www.mongodb.com/docs/database-tools/) (`mongodump`, `mongorestore`). O backup inclui os arquivos (GridFS) porque eles ficam no mesmo banco.

```bash
mongodump --uri="$MONGO_URI" --db=hub_aacd --archive=hub_aacd-AAAAMMDD.archive.gz --gzip
```

Restaurar em um banco de verificação (sem tocar no de produção):

```bash
mongorestore --uri="$MONGO_URI" --archive=hub_aacd-AAAAMMDD.archive.gz --gzip --nsFrom="hub_aacd.*" --nsTo="hub_restore_check.*" --drop
```

Restaurar sobre o banco principal (com a aplicação parada):

```bash
mongorestore --uri="$MONGO_URI" --archive=hub_aacd-AAAAMMDD.archive.gz --gzip --drop
```

Este procedimento foi executado localmente em 26/10/2026 com o MongoDB 8.0.4 e Database Tools 100.10.0: 155 documentos restaurados em `hub_restore_check`, aplicação iniciada sobre o banco restaurado, login, consulta de demanda e download de arquivo GridFS conferidos.

Recomendação: backup diário com retenção de 30 dias, cópia fora do servidor e teste de restauração mensal. Backups contêm dados pessoais de usuários e devem ser criptografados e ter acesso restrito.

## Retenção e exclusão de dados

Dados pessoais armazenados: nome, e-mail e telefone (opcional) de usuários e responsáveis de parceiros; IP e e-mail na auditoria. **Não há dados pessoais de pacientes**: apenas `patientRef`, um identificador interno opaco, visível só à AACD. Os formulários bloqueiam padrões de CPF nesse campo, mas a responsabilidade por não inserir dados pessoais em textos livres é de quem preenche.

| Dado | Retenção técnica atual | Exclusão |
|---|---|---|
| Sessões | expiram em `SESSION_HOURS` (índice TTL) | automática |
| Tokens de senha/convite | 30 min / 72 h (índice TTL), uso único | automática |
| Usuários | enquanto ativos | administrador desativa; desativação encerra sessões. Exclusão definitiva: remover o documento em `users` após decisão institucional (o histórico guarda o nome de quem decidiu, como registro de responsabilidade) |
| Organizações parceiras, impressoras, documentos | enquanto houver relação | sob pedido, após decisão da AACD |
| Demandas, inspeções, histórico | indefinida (rastreabilidade do ciclo da prótese) | **definir com a AACD** o prazo legal/clínico aplicável |
| Auditoria | indefinida | **definir prazo**; implementação sugerida: índice TTL em `audit_log.at` |

Os prazos acima marcados como "definir" dependem de decisão jurídica e clínica da AACD e não foram inventados. Nenhum controle técnico descrito aqui constitui, por si só, conformidade com a LGPD ou com normas da Anvisa.

## Dados de demonstração

Com `SEED_DEMO=true` e banco vazio, a aplicação cria dados **fictícios** (prefixo `[DEMO]`, campo `demo: true`), com usuários `@demo.hub.local` e senha `DEMO_PASSWORD`. Valores de parâmetros de protocolo nesses dados são fictícios e não são referência clínica. Para recomeçar a demonstração, apague o banco de desenvolvimento e reinicie a aplicação.
