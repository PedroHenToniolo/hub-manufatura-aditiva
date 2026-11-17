package hub.banco;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import hub.Aplicacao;
import hub.Configuracao;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.mongodb.client.model.Filters.eq;
import static org.junit.jupiter.api.Assertions.assertEquals;

class DadosDemonstracaoTeste {

    @Test
    void instancesStartingTogetherCreateTheDemoDataOnlyOnce() throws Exception {
        String uri = System.getenv().getOrDefault("MONGO_URI", "mongodb://127.0.0.1:27017");
        Configuracao config = Configuracao.from(Map.of("APP_ENV", "test", "MONGO_URI", uri,
                "MONGO_DB", "hub_test_" + UUID.randomUUID().toString().substring(0, 8), "PBKDF2_ITERATIONS", "1000",
                "SEED_DEMO", "true", "DEMO_PASSWORD", "Demo-Senha-2026",
                "DATA_ENCRYPTION_KEY", "dGVzdGVzLWNoYXZlLWZpY3RpY2lhLTMyLWJ5dGVzLSE="));
        try (MongoClient client = MongoClients.create(uri)) {
            BancoDados db = new BancoDados(client, config.mongoDb());
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                db.ensureIndexes();
                Aplicacao.Services services = Aplicacao.Services.wire(config, db);
                services.settings().get();
                CountDownLatch start = new CountDownLatch(1);
                Callable<Void> seed = () -> {
                    start.await();
                    new DadosDemonstracao(services).seedIfEmpty();
                    return null;
                };
                List<Future<Void>> runs = List.of(pool.submit(seed), pool.submit(seed));
                start.countDown();
                for (Future<Void> run : runs) run.get(60, TimeUnit.SECONDS);

                assertEquals(1, db.organizations.countDocuments(eq("kind", "AACD")));
                assertEquals(5, db.organizations.countDocuments(eq("kind", "PARTNER")));
            } finally {
                pool.shutdownNow();
                db.database.drop();
            }
        }
    }
}
