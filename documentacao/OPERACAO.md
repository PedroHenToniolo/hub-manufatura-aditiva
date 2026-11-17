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
| `DATA_ENCRYPTION_KEY` | chave própria, gerada com `openssl rand -base64 32` | Criptografa telefone e nome do contato dos parceiros (ADR-009). Obrigatória; a de exemplo é recusada em produção. **Guarde uma cópia fora do servidor**: sem ela, os contatos gravados não podem ser lidos. Não troque a chave de um banco com dados |
| `TRUSTED_PROXY` | IP do proxy HTTPS, ou `*` no Vercel | Só conexões vindas dele têm o `X-Forwarded-For` aceito (último salto). `*` aceita de qualquer origem e só é seguro onde a plataforma reescreve o cabeçalho |

## Implantação

Requisitos: Java 21, MongoDB 7 ou 8, proxy HTTPS (ex.: Nginx, Caddy) na frente da aplicação.

```bash
mvn -B package
java -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar target/hub-aacd.jar
```

Lista de verificação antes de publicar (pedir autorização antes de publicar ou contratar serviços):

- [ ] HTTPS no proxy; `COOKIE_SECURE=true`; `PUBLIC_ORIGIN` com o domínio final.
- [ ] MongoDB com autenticação, sem exposição pública, usuário com permissão só no banco do Elo3D.
- [ ] `SEED_DEMO=false` e banco sem dados `demo: true`.
- [ ] Administrador inicial criado por `BOOTSTRAP_ADMIN_*` e variáveis removidas em seguida.
- [ ] Rotina de backup agendada e uma restauração testada.
- [ ] Requisitos técnicos de credenciamento e ponto de entrega definidos pela AACD em Configurações.
- [ ] Revisão jurídica/LGPD e definição institucional de retenção (ver abaixo).
- [ ] Servidor de e-mail: **não implementado**. Até lá, links de senha e convites são gerados pelo administrador (ou pelo gestor do parceiro, no caso de convites para a equipe).

Atrás do proxy, defina `TRUSTED_PROXY` com o IP dele e configure o proxy para acrescentar o IP do cliente ao `X-Forwarded-For`; sem isso, todos os usuários compartilhariam o limite de tentativas do IP do proxy e a auditoria registraria só esse IP. Com `COOKIE_SECURE=true` a aplicação envia `Strict-Transport-Security`.

Falhas de login são contadas por (e-mail, IP): 5 falhas em 15 minutos bloqueiam só aquela combinação, sem impedir o dono da conta de entrar de outro lugar e sem revelar se o e-mail existe.

O limitador de tentativas, o contador de falhas e o cache de configurações ficam em memória e valem para **uma instância**. Para várias instâncias, mova-os para um armazenamento compartilhado.

## Publicar no Vercel (demonstração)

O Vercel roda a aplicação a partir do `Dockerfile` da raiz, pelo [Container Runtime](https://vercel.com/docs/functions/runtimes/container), que está em Beta e existe no plano gratuito. O MongoDB fica fora do Vercel, no MongoDB Atlas. Esta é uma publicação de **demonstração com dados fictícios**; para uso real vale a lista de verificação acima. Publicada assim em 02/11/2026: <https://hub-manufatura-aditiva.vercel.app>.

### 1. Banco no MongoDB Atlas

1. Crie uma conta no MongoDB Atlas e, se ela já tiver outros clusters, um **projeto novo** só para o Elo3D: a liberação de IP do passo 3 vale para o projeto inteiro.
2. Crie o cluster. A tela vem com um plano pago (M10) marcado: escolha **Free**. Escolha a AWS na região N. Virginia (`us-east-1`), perto de onde o Vercel executa por padrão (`iad1`). Uma região distante deixa cada requisição mais lenta.
3. Com **Automate security setup** marcado, o Atlas cria um usuário do banco e mostra a senha **uma única vez**: copie e guarde. Sem essa opção, crie o usuário em **Database Access**, com senha forte. Nos dois casos, deixe o usuário só com `readWrite` no banco `hub_aacd` (**Edit**, **Specific Privileges**) e sem o papel Atlas admin que o assistente atribui: a aplicação não precisa de mais que isso.
4. Em **Network Access**, adicione `0.0.0.0/0`. O Vercel não oferece IP fixo para containers, então a proteção do banco passa a ser a senha do usuário. A conexão com o Atlas usa TLS.
5. Em **Connect**, opção **Drivers**, copie o endereço `mongodb+srv://...`. Ele vem com os marcadores `<db_username>` e `<db_password>`: troque pelos valores reais, sem os sinais `<` e `>`, ou ligue **Show Password** antes de copiar.

### 2. Projeto no Vercel

1. Entre no Vercel com a conta do GitHub e importe o repositório, dando acesso só a ele. Em **Application Preset**, escolha **Container** (o Vercel pode sugerir "Other" por causa do `pom.xml`). O `vercel.json` da raiz fixa o mesmo preset (`"framework": "container"`): sem ele, o `package.json` usado só pelo Knip poderia levar o Vercel a tratar o projeto como Node.
2. Antes do primeiro deploy, cadastre em **Environment Variables**:

| Variável | Valor |
|---|---|
| `PORT` | `8080`. Sem ela, o Vercel procura o servidor na porta 80 |
| `MONGO_URI` | o endereço `mongodb+srv://...` do Atlas |
| `MONGO_DB` | `hub_aacd` |
| `PUBLIC_ORIGIN` | `https://<projeto>.vercel.app`, sem barra no final |
| `TRUSTED_PROXY` | `*`. O Vercel reescreve o `X-Forwarded-For` com o IP do visitante |
| `UPLOAD_MAX_MB` | `4`. O Vercel recusa requisições acima de 4,5 MB |
| `SEED_DEMO` | `true`, para criar os dados fictícios no banco vazio |
| `DEMO_PASSWORD` | uma senha nova e forte, diferente da do `.env.example` (10+ caracteres, letras e números ou símbolos) |
| `DATA_ENCRYPTION_KEY` | uma chave nova de 32 bytes em Base64 (`openssl rand -base64 32`), com cópia guardada num gerenciador de senhas |

`APP_ENV=prod` e `COOKIE_SECURE=true` já vêm do `Dockerfile`.

3. Faça o deploy. Confira o endereço final em **Settings**, **Domains**. Se for diferente do `PUBLIC_ORIGIN` cadastrado, corrija a variável e use **Redeploy**: com a origem errada, login e formulários são recusados pela verificação de CSRF. Pelo mesmo motivo, só o endereço de produção funciona; endereços de pré-visualização (outros branches) não.

Uma variável alterada só vale depois de um **Redeploy** (**Deployments**, três pontos do deploy mais recente, **Redeploy**). Variáveis sensíveis aparecem vazias ao editar; para trocar o valor, remova a variável e cadastre de novo. Depois do primeiro deploy, cada envio para o branch `main` publica de novo automaticamente.

Erros de inicialização mais comuns, vistos em **Logs**:

| Mensagem no log | Causa |
|---|---|
| `bad auth : Authentication failed` | Usuário ou senha errados no `MONGO_URI`, em geral marcadores `<db_username>` ou `<db_password>` não trocados |
| `Connection strings must start with either 'mongodb://' or 'mongodb+srv://'` | `MONGO_URI` vazio ou com algo antes do endereço (espaço, aspas, `MONGO_URI=`) |
| `SEED_DEMO=true exige DEMO_PASSWORD válida` | `DEMO_PASSWORD` com menos de 10 caracteres ou sem letras e números/símbolos |
| `Timed out while waiting for a server` | `0.0.0.0/0` ausente no Network Access do Atlas |
| `Defina DATA_ENCRYPTION_KEY` | Variável ausente |
| `A DATA_ENCRYPTION_KEY configurada não abre os contatos já gravados` | Chave diferente da usada para criptografar o banco; volte à chave original |

### 3. Conferir

- `https://<projeto>.vercel.app/api/health` responde `{"status":"ok"}`.
- Entrar com `admin@demo.hub.local` e a `DEMO_PASSWORD` cadastrada.
- Nos logs do projeto no Vercel, cada requisição da API aparece com `req=<id>`.

### Limitações no Vercel

- Arquivos acima de 4 MB não são aceitos.
- Depois de 5 minutos sem acesso, a instância é desligada. O acesso seguinte espera a aplicação iniciar e conectar ao Atlas.
- O limitador de tentativas e o cache de configurações valem por instância. Sob carga, o Vercel pode abrir mais de uma.
- Qualquer pessoa pode ver o site e se cadastrar como parceiro. Não use dados reais.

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

Com `SEED_DEMO=true` e banco vazio, a aplicação cria dados **fictícios** (prefixo `[DEMO]`, campo `demo: true`), com usuários `@demo.hub.local` e senha `DEMO_PASSWORD`. Valores de parâmetros de protocolo nesses dados são fictícios e não são referência clínica. Quando várias instâncias iniciam juntas (como no Vercel), só a que grava a marca `demo-seed` na coleção `settings` cria os dados. Para recomeçar a demonstração, apague o banco de desenvolvimento inteiro e reinicie a aplicação.
