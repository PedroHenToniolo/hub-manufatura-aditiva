package hub;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Percorre todas as rotas registradas: sem sessão, só a lista pública abaixo responde. */
class RouteProtectionApiTest extends ApiTestBase {

    private static final Set<String> PUBLIC = Set.of(
            "GET /api/health", "GET /api/public/catalog", "GET /api/public/overview", "POST /api/public/partners",
            "POST /api/auth/login", "POST /api/auth/logout", "POST /api/auth/password/forgot", "POST /api/auth/password/reset");

    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private static List<String> apiRoutes() {
        return app.unsafeConfig().pvt.internalRouter.allHttpHandlers().stream()
                .filter(e -> METHODS.contains(e.getEndpoint().getMethod().name()))
                .map(e -> e.getEndpoint().getMethod() + " " + e.getEndpoint().getPath())
                .filter(r -> r.contains(" /api/"))
                .distinct().sorted().toList();
    }

    @Test
    void everyNonPublicRouteRejectsAnonymousRequests() {
        List<String> routes = apiRoutes();
        assertTrue(routes.size() > 50, "rotas encontradas: " + routes.size());
        assertTrue(routes.containsAll(PUBLIC), "a lista pública só pode citar rotas que existem");
        Session anonymous = new Session();
        List<String> open = new ArrayList<>();
        for (String route : routes) {
            if (PUBLIC.contains(route)) continue;
            String method = route.substring(0, route.indexOf(' '));
            String path = concrete(route.substring(route.indexOf(' ') + 1));
            Response r = switch (method) {
                case "GET" -> anonymous.get(path);
                case "POST" -> anonymous.post(path, Map.of());
                case "PUT" -> anonymous.put(path, Map.of());
                case "DELETE" -> anonymous.delete(path);
                default -> throw new IllegalStateException("método não previsto no teste: " + route);
            };
            if (r.status() != 401) open.add(route + " respondeu " + r.status());
        }
        assertEquals(List.of(), open);
    }

    /**
     * Preenche os parâmetros do caminho com valores que não existem e envia corpo vazio: a sessão tem de ser
     * conferida antes de qualquer outra validação, senão um anônimo recebe 400 ou 404 em vez de 401.
     */
    private static String concrete(String path) {
        return path.replace("{n}", "1").replaceAll("\\{[^}]+}", "000000000000000000000000");
    }
}
