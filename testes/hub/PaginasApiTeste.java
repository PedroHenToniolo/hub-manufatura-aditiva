package hub;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Uma pasta por página em site/: cada uma abre pelo seu index.html, sem ".html" no endereço. */
class PaginasApiTeste extends BaseTesteApi {
    private static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    private static final Path SITE = Path.of("site");

    private static HttpResponse<String> get(String path) {
        try {
            return HTTP.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Pastas de site/ que são páginas (todas menos a comum). */
    private static List<String> paginas() throws IOException {
        try (Stream<Path> s = Files.list(SITE)) {
            return s.filter(Files::isDirectory).map(p -> p.getFileName().toString()).filter(n -> !n.equals("comum")).sorted().toList();
        }
    }

    private static List<Path> arquivos(String extensao) throws IOException {
        try (Stream<Path> s = Files.walk(SITE)) {
            return s.filter(p -> p.toString().endsWith(extensao)).sorted().toList();
        }
    }

    @Test
    void everyFolderOfSiteOpensByItsIndex() throws IOException {
        List<String> paginas = paginas();
        assertTrue(paginas.containsAll(List.of("pagina-inicial", "entrar", "cadastro", "plataforma")), paginas.toString());
        for (String pagina : paginas) {
            assertTrue(Files.exists(SITE.resolve(pagina).resolve("index.html")), pagina + " sem index.html");
            HttpResponse<String> r = get("/" + pagina + "/");
            assertEquals(200, r.statusCode(), pagina);
            assertTrue(r.headers().firstValue("Content-Type").orElse("").startsWith("text/html"), pagina);
            assertTrue(r.headers().firstValue("Content-Security-Policy").isPresent(), pagina + " sem cabeçalhos de segurança");
            assertTrue(r.body().contains("<title>"), pagina);
        }
    }

    @Test
    void addressWithoutFinalSlashGoesToTheFolder() {
        HttpResponse<String> r = get("/entrar?next=%23%2Fconta");
        assertTrue(r.statusCode() >= 300 && r.statusCode() < 400, "status " + r.statusCode());
        assertTrue(r.headers().firstValue("Location").orElse("").endsWith("/entrar/?next=%23%2Fconta"), r.headers().map().toString());
    }

    @Test
    void homeAlsoOpensAtRoot() {
        HttpResponse<String> raiz = get("/");
        assertEquals(200, raiz.statusCode(), "Location: " + raiz.headers().firstValue("Location").orElse("-"));
        assertEquals(get("/pagina-inicial/").body(), raiz.body());
        // Os arquivos da página inicial também respondem na raiz, porque o index.html os chama pelo nome.
        assertEquals(200, get("/index.js").statusCode());
        assertEquals(200, get("/index.css").statusCode());
    }

    @Test
    void unknownPageIsNotFound() {
        assertEquals(404, get("/pagina-que-nao-existe/").statusCode());
    }

    /** Todo arquivo citado num index.html (CSS, script, ícone, link para outra página) existe na pasta site/. */
    @Test
    void everyFileReferencedByThePagesExists() throws IOException {
        Pattern ref = Pattern.compile("(?:href|src)=\"([^\"#?]+)");
        List<String> faltando = new ArrayList<>();
        for (String pagina : paginas()) {
            Matcher m = ref.matcher(Files.readString(SITE.resolve(pagina).resolve("index.html")));
            while (m.find()) {
                String alvo = m.group(1);
                if (alvo.startsWith("http")) continue;
                if (!existe(URI.create("http://x/" + pagina + "/").resolve(alvo).getPath())) faltando.add(pagina + ": " + alvo);
            }
        }
        assertEquals(List.of(), faltando);
    }

    /** Todo import dos scripts aponta para um arquivo que existe, e nada mais cita endereço terminado em ".html". */
    @Test
    void scriptImportsResolveAndNothingLinksToHtmlFiles() throws IOException {
        Pattern imp = Pattern.compile("from '(\\.[^']+)'");
        Pattern html = Pattern.compile("/[a-z-]+\\.html");
        List<String> problemas = new ArrayList<>();
        for (Path js : arquivos(".js")) {
            String texto = Files.readString(js);
            Matcher m = imp.matcher(texto);
            while (m.find()) if (!Files.exists(js.getParent().resolve(m.group(1)).normalize())) problemas.add(js + ": import " + m.group(1));
            Matcher h = html.matcher(texto);
            while (h.find()) problemas.add(js + ": " + h.group());
        }
        for (Path page : arquivos(".html")) {
            Matcher h = html.matcher(Files.readString(page));
            while (h.find()) problemas.add(page + ": " + h.group());
        }
        assertEquals(List.of(), problemas);
    }

    /** Caminho do site (como o navegador o resolve) para o arquivo em site/: uma pasta vale pelo seu index.html. */
    private static boolean existe(String caminho) {
        String c = caminho.replaceFirst("^(/\\.\\.)+", "");
        if (c.equals("/")) return Files.exists(SITE.resolve("pagina-inicial/index.html"));
        Path p = SITE.resolve(c.substring(1));
        return c.endsWith("/") ? Files.exists(p.resolve("index.html")) : Files.isRegularFile(p);
    }
}
