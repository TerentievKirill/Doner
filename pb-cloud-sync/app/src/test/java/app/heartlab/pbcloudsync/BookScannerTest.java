package app.heartlab.pbcloudsync;

import java.io.File;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class BookScannerTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void acceptsBroadBookAndDocumentFormatsCaseInsensitively() {
        for (String ext : new String[]{"fb2","fb2.zip","epub","epub3","pdf","djvu","djv","mobi","azw","azw3","prc","pdb","chm","cbz","cbr","rtf","txt","doc","docx","html","htm"}) {
            assertTrue(ext, BookScanner.isBook("book." + ext));
            assertTrue(ext, BookScanner.isBook("book." + ext.toUpperCase(java.util.Locale.ROOT)));
        }
        for (String ext : new String[]{"zip","apk","jpg","png","mp3","mp4","exe","epub.part","pdf.crdownload","fb2.zip.tmp"}) {
            assertFalse(ext, BookScanner.isBook("book." + ext));
        }
    }

    @Test public void scansMoreThanTenBooksIncludingNestedFolders() throws Exception {
        File root = temp.newFolder("Download");
        File nested = new File(root, "nested");
        assertTrue(nested.mkdir());
        for (int i = 0; i < 25; i++) {
            Files.write(new File(i < 12 ? root : nested, "book" + i + ".EPUB").toPath(), new byte[]{1});
        }
        Files.write(new File(nested, "unfinished.pdf.part").toPath(), new byte[]{1});
        Files.write(new File(root, "picture.jpg").toPath(), new byte[]{1});
        assertTrue(new File(root, "empty.fb2").createNewFile());
        BookScanner.Result result = BookScanner.scanDirectory(root);
        assertEquals(25, result.books.size());
        assertTrue(result.books.contains("nested" + File.separator + "book24.EPUB"));
        assertEquals(0, result.inaccessible);
    }
}
