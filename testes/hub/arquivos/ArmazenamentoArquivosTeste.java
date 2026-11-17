package hub.arquivos;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArmazenamentoArquivosTeste {

    @Test
    void sanitizeKeepsOnlyTheBaseNameAndSafeCharacters() {
        assertEquals("passwd", ArmazenamentoArquivos.sanitize("../../etc/passwd"));
        assertEquals("evil_.stl", ArmazenamentoArquivos.sanitize("C:\\temp\\evil\".stl"));
        assertEquals("encaixe mão (v2).stl", ArmazenamentoArquivos.sanitize("encaixe mão (v2).stl"));
        assertEquals("arquivo.htaccess", ArmazenamentoArquivos.sanitize(".htaccess"));
    }

    @Test
    void contentDispositionHasAsciiFallbackAndUtf8Name() {
        String header = ArmazenamentoArquivos.contentDisposition("relatório inspeção.pdf");
        assertEquals("attachment; filename=\"relat_rio inspe__o.pdf\"; filename*=UTF-8''relat%C3%B3rio%20inspe%C3%A7%C3%A3o.pdf", header);
    }

    @Test
    void contentDispositionCannotBreakOutOfTheQuotedValue() {
        String header = ArmazenamentoArquivos.contentDisposition("a\"; x=\"y.stl");
        assertTrue(header.startsWith("attachment; filename=\"a__ x=_y.stl\"; filename*=UTF-8''"), header);
    }
}
