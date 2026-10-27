package hub.files;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FileStoreTest {

    @Test
    void sanitizeKeepsOnlyTheBaseNameAndSafeCharacters() {
        assertEquals("passwd", FileStore.sanitize("../../etc/passwd"));
        assertEquals("evil_.stl", FileStore.sanitize("C:\\temp\\evil\".stl"));
        assertEquals("encaixe mão (v2).stl", FileStore.sanitize("encaixe mão (v2).stl"));
        assertEquals("arquivo.htaccess", FileStore.sanitize(".htaccess"));
    }

    @Test
    void contentDispositionHasAsciiFallbackAndUtf8Name() {
        String header = FileStore.contentDisposition("relatório inspeção.pdf");
        assertEquals("attachment; filename=\"relat_rio inspe__o.pdf\"; filename*=UTF-8''relat%C3%B3rio%20inspe%C3%A7%C3%A3o.pdf", header);
    }

    @Test
    void contentDispositionCannotBreakOutOfTheQuotedValue() {
        String header = FileStore.contentDisposition("a\"; x=\"y.stl");
        assertTrue(header.startsWith("attachment; filename=\"a__ x=_y.stl\"; filename*=UTF-8''"), header);
    }
}
