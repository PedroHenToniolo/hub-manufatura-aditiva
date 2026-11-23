# Elo3D: Central de controle de solicitações de próteses em 3D (AACD e Instituto Mauá)

O Elo3D é a plataforma web que conecta as demandas de próteses e componentes impressos em 3D da AACD à capacidade produtiva de universidades, FabLabs, empresas e voluntários (com foco inicial na rede do Grande ABC): credenciamento de parceiros, inventário de impressoras e materiais, protocolos técnicos versionados, recomendação de parceiros por regras explicadas, distribuição, produção, inspeção, entrega e rastreabilidade de todo o ciclo.

A plataforma **registra decisões de profissionais** da AACD. Ela não define critérios clínicos, não certifica automaticamente uma peça e não substitui a aprovação da AACD.

Até 09/11/2026 o projeto se chamava "Hub de Manufatura Aditiva para Saúde". Os nomes técnicos vêm dessa fase e continuam os mesmos: pacote Java `hub`, arquivo `hub-aacd.jar`, banco `hub_aacd`, usuários de demonstração `@demo.hub.local` e o endereço publicado no Vercel.

- Especificação, perfis, fluxos e modelo de dados: [documentacao/ESPECIFICACAO.md](documentacao/ESPECIFICACAO.md)
- Arquitetura e decisões (ADRs): [documentacao/ARQUITETURA.md](documentacao/ARQUITETURA.md)
- API REST: [documentacao/API.md](documentacao/API.md)
- Operação, implantação, backup/restauração e retenção de dados: [documentacao/OPERACAO.md](documentacao/OPERACAO.md)
- Rastreabilidade requisito → implementação → verificação: [documentacao/RASTREABILIDADE.md](documentacao/RASTREABILIDADE.md)

## Como o site funciona

O Elo3D tem dois lados: a AACD, que registra o que precisa ser produzido, e os parceiros, que produzem as peças.

1. **O parceiro se cadastra** em `/cadastro/`, com os dados da organização, das impressoras e dos materiais. O sistema faz uma pré-verificação automática e o cadastro fica "Em análise".
2. **A AACD analisa o cadastro.** O administrador ou o responsável técnico confere os dados em *Parceiros e credenciamento* e aprova, pede correções ou rejeita. Só depois da aprovação o parceiro recebe trabalhos e convida a própria equipe.
3. **A equipe da AACD registra uma demanda**: a peça, a prioridade, o prazo, os requisitos técnicos e os arquivos.
4. **O sistema recomenda parceiros.** Primeiro tira quem não atende os requisitos obrigatórios (credenciamento vigente, impressora disponível, tecnologia, materiais e volume de impressão). Depois ordena os outros por disponibilidade, prazo, proximidade e carga de trabalho, e mostra como cada pontuação foi calculada. A equipe escolhe o parceiro e envia a solicitação.
5. **O parceiro aceita ou recusa** em *Solicitações e trabalhos*. Ao aceitar, recebe os arquivos e o protocolo de produção.
6. **O parceiro produz** e registra o andamento e as ocorrências, até mandar a peça para inspeção.
7. **O responsável técnico da AACD inspeciona** a peça: aprova, pede retrabalho ou reprova. Depois da aprovação, a entrega é registrada e a demanda é concluída.

Cada passo muda a situação da demanda (de "Demanda aberta" até "Concluída") e fica guardado no histórico.

## Como acessar cada página

Site publicado, com dados fictícios: <https://hub-manufatura-aditiva.vercel.app>. Rodando na sua máquina: <http://localhost:8080> (veja [Executar localmente](#executar-localmente)). Os endereços abaixo valem para os dois: é só colocar um deles na frente, por exemplo `https://hub-manufatura-aditiva.vercel.app/entrar/`.

### Páginas públicas

| Endereço | Página | Para que serve |
|---|---|---|
| `/` | Início | Apresenta o Elo3D, os números atuais da rede e como o processo funciona. |
| `/como-participar/` | Como participar | Requisitos, etapas e perguntas frequentes para quem quer ser parceiro produtor. |
| `/cadastro/` | Cadastro de parceiro | Formulário de cadastro de laboratórios, FabLabs, empresas e voluntários. |
| `/entrar/` | Entrar | Acesso com e-mail e senha. Depois do login, abre a área logada. |
| `/recuperar-senha/` | Recuperar senha | Pede o link para criar uma senha nova. |
| `/redefinir-senha/` | Definir nova senha | Abre pelo link recebido por e-mail (`/redefinir-senha/#token=...`), não direto. |

Cada endereço é uma pasta de `site/` com o seu `index.html`: `/entrar/` abre `site/entrar/index.html`. Quem digitar o endereço sem a barra final (`/entrar`) é levado para `/entrar/`. Os endereços antigos terminados em `.html` não existem mais.

### Área logada

A área logada fica em `/plataforma/`. O menu mostra só as telas do perfil de quem entrou. Sem sessão, o endereço leva para `/entrar/` e, depois do login, volta para a tela pedida.

Depois do login, cada perfil começa numa tela:

- Equipe AACD e responsável técnico: `/plataforma/#/painel`
- Parceiro: `/plataforma/#/parceiro`
- Administrador: `/plataforma/#/parceiros?status=EM_ANALISE` (cadastros aguardando aprovação)

As telas usam o trecho depois do `#`:

| Endereço | Tela | Quem acessa |
|---|---|---|
| `/plataforma/#/painel` | Painel da AACD | Equipe AACD e responsável técnico |
| `/plataforma/#/demandas` | Demandas | Equipe AACD e responsável técnico |
| `/plataforma/#/demandas/nova` | Nova demanda | Equipe AACD |
| `/plataforma/#/producao` | Produção e acompanhamento | Equipe AACD e responsável técnico |
| `/plataforma/#/qualidade` | Qualidade e validação | Equipe AACD e responsável técnico |
| `/plataforma/#/protocolos` | Protocolos e arquivos | Equipe AACD e responsável técnico |
| `/plataforma/#/parceiros` | Parceiros e credenciamento | Administrador, equipe AACD e responsável técnico |
| `/plataforma/#/rede` | Inventário da rede | Administrador, equipe AACD e responsável técnico |
| `/plataforma/#/relatorios` | Relatórios operacionais | Administrador, equipe AACD e responsável técnico |
| `/plataforma/#/parceiro` | Painel do parceiro | Parceiro |
| `/plataforma/#/trabalhos` | Solicitações e trabalhos | Parceiro (os trabalhos aparecem depois da aprovação) |
| `/plataforma/#/impressoras` | Impressoras e materiais | Parceiro |
| `/plataforma/#/disponibilidade` | Disponibilidade | Parceiro |
| `/plataforma/#/organizacao` | Organização e equipe | Parceiro |
| `/plataforma/#/admin/usuarios` | Usuários e perfis | Administrador |
| `/plataforma/#/admin/instituicoes` | Instituições | Administrador |
| `/plataforma/#/admin/configuracoes` | Configurações | Administrador |
| `/plataforma/#/admin/auditoria` | Auditoria | Administrador |
| `/plataforma/#/conta` | Minha conta | Todos os perfis |

Os detalhes abrem a partir das listas, com o identificador no fim do endereço: `/plataforma/#/demandas/<id>`, `/plataforma/#/trabalhos/<id>`, `/plataforma/#/parceiros/<id>` e `/plataforma/#/protocolos/<id>`.

### Passo a passo com os usuários de demonstração

Os usuários de demonstração estão na tabela de [Executar localmente](#executar-localmente). Na sua máquina, a senha de todos é o valor de `DEMO_PASSWORD` no `.env`. A senha do site publicado fica nas variáveis do Vercel e não está no repositório.

1. Abra `/cadastro/` e cadastre um laboratório com dados fictícios. No fim, a tela mostra o resultado da pré-verificação e avisa que o cadastro depende da aprovação da AACD.
2. Entre em `/entrar/` como `admin@demo.hub.local`. A primeira tela já lista os cadastros aguardando aprovação: abra o laboratório e aprove.
3. Saia pelo menu do usuário e entre como `equipe@demo.hub.local`. Em *Demandas*, abra uma demanda com a situação "Demanda aberta", veja a recomendação de parceiros e envie a solicitação ao parceiro escolhido.
4. Entre como `parceiro.maua@demo.hub.local` (FabLab Universitário Mauá). Em *Solicitações e trabalhos*, abra o pedido que espera resposta e aceite.
5. Entre como `tecnico@demo.hub.local` para registrar a inspeção das peças que estão em "Aguardando inspeção".

## Tecnologias

Java 21 · Javalin 6 · driver oficial do MongoDB 5 · MongoDB 7/8 (arquivos em GridFS) · HTML5, CSS e JavaScript puro (módulos ES, sem framework e sem etapa de build) · JUnit 5. Python não é usado (não houve necessidade). O Node.js entra só na análise de código sem uso (Knip); o site não depende dele.

## Executar localmente

Pré-requisitos: **JDK 21**, **Maven 3.9** e **MongoDB 7 ou 8** rodando em `127.0.0.1:27017`.

```bash
cp .env.example .env
```

```bash
mvn -B package
```

```bash
java -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar target/hub-aacd.jar
```

Acesse <http://localhost:8080>. Com `SEED_DEMO=true` (padrão do `.env.example`) e o banco vazio, são criados **dados fictícios de demonstração**, identificados por `[DEMO]`. A senha de todos os usuários de demonstração é o valor de `DEMO_PASSWORD` no seu `.env`.

| Usuário (`@demo.hub.local`) | Perfil |
|---|---|
| `admin` | Administrador |
| `equipe` | Equipe AACD |
| `tecnico` | Responsável técnico/clínico |
| `coordenacao` | Equipe AACD + responsável técnico (perfis acumulados) |
| `parceiro.maua`, `parceiro.santoandre` | Parceiros credenciados |
| `voluntario.sbc` | Parceiro com pendências (sem acesso a trabalhos) |
| `empresa.diadema` | Parceiro aguardando aprovação (sem acesso a trabalhos) |
| `fablab.saocaetano` | Parceiro suspenso |

### Cadastro e aprovação de parceiros

Quem se cadastra pelo site entra na plataforma, mas só acessa trabalhos e convida a equipe depois que o administrador ou o responsável técnico aprova o credenciamento. O administrador encontra os cadastros pendentes ao entrar (Parceiros e credenciamento, filtro "Aguardando aprovação"). Regras completas em [documentacao/ESPECIFICACAO.md §3.1](documentacao/ESPECIFICACAO.md#31-credenciamento-e-aprovação-de-parceiro).

### Ambiente desta máquina (Windows, sem instalação global)

Neste repositório as ferramentas foram baixadas para `.tools/` (ignorado pelo git): JDK 21 Temurin, Maven 3.9.9, MongoDB 8.0.4 e Database Tools. Para usá-las num terminal PowerShell:

```powershell
. .\.tools\env.ps1
```

```powershell
mongod --dbpath .data\mongo --bind_ip 127.0.0.1 --port 27017
```

O MongoDB 8.3 instalado no sistema não inicia neste Windows 10 (erro `0xC0000139`); por isso foi usado o 8.0 portátil.

## Testes

```bash
mvn -B test
```

Os testes de integração sobem a aplicação real numa porta livre e criam um banco MongoDB exclusivo por classe (`hub_test_*`, apagado ao final); exigem MongoDB em `MONGO_URI` (padrão `mongodb://127.0.0.1:27017`). A suíte cobre regras de negócio (máquina de estados, correspondência, pré-verificação, credenciamento, inspeção, protocolos), permissões, validação, segurança (CSRF, injeção NoSQL, bloqueio de conta, cabeçalhos), os endereços das páginas e fluxos ponta a ponta, incluindo acesso indevido e concorrência na reserva de impressoras.

O mesmo comando mede a cobertura com o JaCoCo e grava o relatório em `target/site/jacoco/index.html`. Em 23/11/2026: 163 testes, 88,3% das linhas e 67,8% dos ramos do backend.

### Código sem uso (Knip)

O [Knip](https://knip.dev) aponta arquivos, exportações e dependências sem uso no JavaScript do site. Exige Node.js 20 ou mais novo, só para esta análise:

```bash
npm install
```

```bash
npm run knip
```

Sem nada a apontar, o comando termina sem mensagens. O `knip.json` usa como entrada o `index.js` de cada pasta de página (`site/*/index.js`), porque o Knip não lê HTML. Uma página nova entra sozinha, desde que o script dela se chame `index.js`. O Knip não analisa Java nem CSS.

## Estrutura

Na raiz do repositório:

```
site/                o site, com uma pasta por página (index.html, index.css e index.js de cada uma)
  pagina-inicial/    página inicial, que também responde em /
  como-participar/   requisitos e etapas para ser parceiro
  cadastro/          cadastro de parceiro
  entrar/            login
  recuperar-senha/   pedido de nova senha
  redefinir-senha/   nova senha pelo link recebido
  plataforma/        área logada, com rotas por # e uma tela por arquivo em telas/
  comum/             o que todas as páginas usam: base.css, api.js, interface.js, campos-impressora.js e marca.svg
java/hub/            backend Java por módulo
  autenticacao/      sessão, senha (PBKDF2), perfis e matriz de permissões
  parceiros/         parceiros, pré-verificação, credenciamento, inventário
  protocolos/        protocolos técnicos versionados
  demandas/          demandas, máquina de estados, arquivos, inspeção, histórico
  recomendacao/      recomendação determinística de parceiros
  relatorios/ administracao/ auditoria/ arquivos/ comum/
api/hub/api/         API REST: rotas, filtros HTTP (segurança, CSRF, sessão, erros)
banco/hub/banco/     MongoDB: coleções, índices e dados de demonstração
testes/hub/          testes unitários e de integração (classes terminadas em Teste)
documentacao/        especificação, arquitetura, API, operação, rastreabilidade, entrega
```

O Maven compila `java/`, `api/` e `banco/` juntos (pacote Java `hub`) e empacota a pasta `site/` como o site servido pelo Javalin. Cada pasta de página tem um `index.html`, que chama os arquivos da própria pasta pelo nome (`index.css`, `index.js`) e os comuns por `../comum/`. Por isso a página abre pelo nome da pasta, sem `.html`: `site/entrar/index.html` responde em `/entrar/`. A única configuração em Java é a da página inicial, que também responde na raiz (`/`), em `java/hub/Aplicacao.java`.

Para criar uma página nova, basta criar uma pasta em `site/` com um `index.html`. O teste `PaginasApiTeste` confere se toda pasta abre pelo endereço e se todo arquivo citado nas páginas e todo `import` dos scripts existem.

## Situação

Ver o relatório de entrega em [documentacao/ENTREGA.md](documentacao/ENTREGA.md): o que foi implementado, verificado, limitações e pendências. Nada foi publicado para uso real.

Demonstração com dados fictícios: <https://hub-manufatura-aditiva.vercel.app> (Vercel, com o banco no MongoDB Atlas). Para publicar outra, siga [documentacao/OPERACAO.md](documentacao/OPERACAO.md#publicar-no-vercel-demonstração).
