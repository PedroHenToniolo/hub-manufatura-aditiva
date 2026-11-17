# Elo3D: Central de controle de solicitações de próteses em 3D (AACD e Instituto Mauá)

O Elo3D é a plataforma web que conecta as demandas de próteses e componentes impressos em 3D da AACD à capacidade produtiva de universidades, FabLabs, empresas e voluntários (com foco inicial na rede do Grande ABC): credenciamento de parceiros, inventário de impressoras e materiais, protocolos técnicos versionados, recomendação de parceiros por regras explicadas, distribuição, produção, inspeção, entrega e rastreabilidade de todo o ciclo.

A plataforma **registra decisões de profissionais** da AACD. Ela não define critérios clínicos, não certifica automaticamente uma peça e não substitui a aprovação da AACD.

Até 09/11/2026 o projeto se chamava "Hub de Manufatura Aditiva para Saúde". Os nomes técnicos vêm dessa fase e continuam os mesmos: pacote Java `hub`, arquivo `hub-aacd.jar`, banco `hub_aacd`, usuários de demonstração `@demo.hub.local` e o endereço publicado no Vercel.

- Especificação, perfis, fluxos e modelo de dados: [documentacao/ESPECIFICACAO.md](documentacao/ESPECIFICACAO.md)
- Arquitetura e decisões (ADRs): [documentacao/ARQUITETURA.md](documentacao/ARQUITETURA.md)
- API REST: [documentacao/API.md](documentacao/API.md)
- Operação, implantação, backup/restauração e retenção de dados: [documentacao/OPERACAO.md](documentacao/OPERACAO.md)
- Rastreabilidade requisito → implementação → verificação: [documentacao/RASTREABILIDADE.md](documentacao/RASTREABILIDADE.md)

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

Quem se cadastra pelo site entra na plataforma, mas só acessa trabalhos e convida a equipe depois que o administrador ou o responsável técnico aprova o credenciamento. O administrador encontra os cadastros pendentes ao entrar (Rede de parceiros, filtro "Aguardando aprovação"). Regras completas em [documentacao/ESPECIFICACAO.md §3.1](documentacao/ESPECIFICACAO.md#31-credenciamento-e-aprovação-de-parceiro).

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

Os testes de integração sobem a aplicação real numa porta livre e criam um banco MongoDB exclusivo por classe (`hub_test_*`, apagado ao final); exigem MongoDB em `MONGO_URI` (padrão `mongodb://127.0.0.1:27017`). A suíte cobre regras de negócio (máquina de estados, correspondência, pré-verificação, credenciamento, inspeção, protocolos), permissões, validação, segurança (CSRF, injeção NoSQL, bloqueio de conta, cabeçalhos) e fluxos ponta a ponta, incluindo acesso indevido e concorrência na reserva de impressoras.

O mesmo comando mede a cobertura com o JaCoCo e grava o relatório em `target/site/jacoco/index.html`. Em 09/11/2026: 157 testes, 88,3% das linhas e 67,5% dos ramos do backend.

### Código sem uso (Knip)

O [Knip](https://knip.dev) aponta arquivos, exportações e dependências sem uso no JavaScript do site. Exige Node.js 20 ou mais novo, só para esta análise:

```bash
npm install
```

```bash
npm run knip
```

Sem nada a apontar, o comando termina sem mensagens. O `knip.json` lista como entrada os quatro scripts carregados pelas páginas HTML (`plataforma/principal.js`, `publico/inicio.js`, `publico/cadastro.js`, `publico/paginas-autenticacao.js`), porque o Knip não lê HTML: uma página nova com script próprio precisa entrar nessa lista. O Knip não analisa Java nem CSS. O `.mcp.json` registra o servidor `@knip/mcp` para o Claude Code, com as ferramentas `knip-run` e `knip-docs`.

## Estrutura

Uma pasta por tipo de arquivo, na raiz do repositório:

```
html/                páginas do site (index.html é a inicial; plataforma.html é a área logada, com rotas por hash)
css/                 estilos
javascript/          scripts do navegador (módulos ES)
  publico/           páginas públicas: início, cadastro, entrar e senha
  plataforma/        área logada: roteador (principal.js) e telas/
imagens/             marca e ícone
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

O Maven compila `java/`, `api/` e `banco/` juntos (pacote Java `hub`) e empacota `html/`, `css/`, `javascript/` e `imagens/` como o site servido pelo Javalin. Os endereços seguem as pastas: `/css/base.css`, `/javascript/...`, `/imagens/marca.svg`; as páginas de `html/` ficam na raiz do site (`/entrar.html`, `/plataforma.html`).

## Situação

Ver o relatório de entrega em [documentacao/ENTREGA.md](documentacao/ENTREGA.md): o que foi implementado, verificado, limitações e pendências. Nada foi publicado para uso real.

Demonstração com dados fictícios: <https://hub-manufatura-aditiva.vercel.app> (Vercel, com o banco no MongoDB Atlas). Para publicar outra, siga [documentacao/OPERACAO.md](documentacao/OPERACAO.md#publicar-no-vercel-demonstração).
