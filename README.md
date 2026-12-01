# Elo3D

Projeto acadêmico do Instituto Mauá sobre a produção de próteses e componentes em impressoras 3D para a AACD. A equipe registra o pedido e escolhe um parceiro com impressora, material e disponibilidade compatíveis. Na mesma demanda, o parceiro acompanha a fabricação e a AACD registra a inspeção e a entrega. Os exemplos usam dados fictícios.

## Rodar no Windows

Abra dois terminais na pasta do projeto. Nesta máquina, o inicializador encontra o Java e o MongoDB em `.tools`. O comando fixa a conexão com o banco em `127.0.0.1:27017`, inclusive quando o `.env` aponta para outro servidor. Com o arquivo `target/hub-aacd.jar` já compilado, a apresentação funciona sem internet.

1. No primeiro terminal, inicie o banco e deixe a janela aberta.

   ```powershell
   .\iniciar.cmd banco
   ```

2. No segundo terminal, inicie o site. Se o MongoDB já estiver rodando em `127.0.0.1:27017`, pode começar por aqui.

   ```powershell
   .\iniciar.cmd
   ```

3. Abra [o Elo3D local](http://localhost:8080). Para conferir a conexão com o banco, abra [a verificação de saúde](http://localhost:8080/api/health). A resposta esperada é `{"status":"ok"}`.

Para encerrar, pressione **Ctrl+C** no terminal do site e depois no do banco. Se o Windows perguntar se deseja finalizar o arquivo em lotes, confirme. O MongoDB guarda as alterações em `.data/mongo` quando iniciado pelo comando acima.

**Em outro PC com Windows**, instale o JDK 21, o Maven 3.9 e o MongoDB 7 ou 8, com os comandos disponíveis no `PATH`. O inicializador copia `.env.example` para `.env` na primeira execução. Se faltar o JAR, ele também compila o projeto. Faça a primeira compilação com internet para o Maven baixar as dependências. Depois de alterar o código ou os textos do site, pare o site, rode `.\iniciar.cmd compilar` e inicie-o novamente.

No Linux ou macOS, use as mesmas versões e inicie o serviço local do MongoDB. Estes comandos preparam e iniciam o site na raiz de uma cópia nova do projeto.

```sh
cp -n .env.example .env
mvn -B -DskipTests package
java -jar target/hub-aacd.jar
```

## Roteiro para a apresentação

Em um banco vazio, `SEED_DEMO=true` prepara contas, parceiros, impressoras e pedidos em diferentes etapas. As contas abaixo usam a senha definida em `DEMO_PASSWORD` no `.env` quando os exemplos foram criados. Entre pela [página de acesso local](http://localhost:8080/entrar/).

| Conta | O que mostrar |
| --- | --- |
| `equipe@demo.hub.local` | Em **Demandas**, abra **[DEMO] Encaixe de mão infantil**. Mostre quais impressoras atendem ao pedido e o que compõe a pontuação de cada parceiro. |
| `parceiro.maua@demo.hub.local` | Em **Solicitações e trabalhos**, abra **[DEMO] Adaptador de preensão**. Esse é o pedido que começa aguardando a resposta do FabLab Mauá. |
| `tecnico@demo.hub.local` | Em **Qualidade e validação**, abra **[DEMO] Dedo articulado (par)**. A peça chega à inspeção com o registro de produção do parceiro. |
| `admin@demo.hub.local` | Em **Parceiros e credenciamento**, abra o cadastro que aguarda aprovação para mostrar a análise da organização. |

Para apresentar o ciclo inteiro com uma única conta, entre como equipe. Em **Demandas**, clique no código do **Encaixe de mão adulto** com a situação **Concluída**. A seção **Histórico e rastreabilidade** reúne a atribuição, a fabricação, a inspeção e a entrega. Se aceitar um pedido ou registrar uma inspeção durante o ensaio, essa decisão continuará gravada na apresentação.

## Estrutura

| Pasta | Responsabilidade |
| --- | --- |
| `java/hub/` | Regras de credenciamento, recomendação, produção e inspeção, além da inicialização do servidor Javalin. |
| `api/` | Rotas HTTP, sessões e controle de acesso. |
| `banco/` | Coleções e índices do MongoDB, arquivos no GridFS e dados de demonstração. |
| `site/` | Páginas HTML, CSS e módulos JavaScript servidos pelo mesmo JAR da API. |
| `testes/` | Testes JUnit das regras e dos fluxos completos com o banco. |

Com o MongoDB local em execução e Java 21 e Maven disponíveis no terminal, rode `mvn test`. Os testes de integração criam bancos temporários próprios. O relatório de cobertura fica em `target/site/jacoco/index.html`.

A [especificação](documentacao/ESPECIFICACAO.md) descreve os perfis e as regras de negócio. Consulte também a [referência da API](documentacao/API.md), as [decisões de arquitetura](documentacao/ARQUITETURA.md) e as [orientações de publicação e backup](documentacao/OPERACAO.md). A demonstração hospedada tem seu próprio banco. [Abrir a versão na Vercel](https://hub-manufatura-aditiva.vercel.app/).
