package app.heartlab.pbcloudsync;

import java.io.File;
import java.nio.file.Files;
import java.util.*;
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
        BookScanner.Result result = BookScanner.scanDirectories(Collections.singletonList(root),new HashSet<>(BookScanner.FORMATS));
        assertEquals(25, result.books.size());
        assertTrue(result.books.contains(new File(nested,"book24.EPUB").getCanonicalPath()));
        assertEquals(0, result.inaccessible);
    }

    @Test public void multipleFoldersAndChosenExtensionsDeduplicatePaths() throws Exception {
        File root=temp.newFolder("Download"), nested=new File(root,"nested"), other=temp.newFolder("Books");
        assertTrue(nested.mkdir());
        File ebook=new File(root,"a.epub"), nestedBook=new File(nested,"b.FB2.ZIP"), third=new File(other,"c.epub");
        for(File f:Arrays.asList(ebook,nestedBook,third,new File(root,"private.pdf"),new File(other,"raw.fb2"),new File(other,"e.epub.part"))){
            Files.write(f.toPath(),new byte[]{1});
        }
        BookScanner.Result result=BookScanner.scanDirectories(Arrays.asList(nested,root,other),new HashSet<>(Arrays.asList("epub","fb2.zip")));
        assertEquals(new HashSet<>(Arrays.asList(ebook.getCanonicalPath(),nestedBook.getCanonicalPath(),third.getCanonicalPath())),new HashSet<>(result.books));
        assertEquals(3,result.books.size());
        assertTrue(BookScanner.allowed(result,third.getCanonicalFile()));
        assertFalse(BookScanner.allowed(result,new File(root,"private.pdf").getCanonicalFile()));
        assertFalse(BookScanner.allowed(result,temp.getRoot().getCanonicalFile()));
        assertFalse(BookScanner.isBook("book.fb2.zip",Collections.singleton("fb2")));
    }

    @Test public void emptyFormatSelectionUploadsNothingAndMissingFolderIsReported() throws Exception {
        File root=temp.newFolder("Books");
        Files.write(new File(root,"a.epub").toPath(),new byte[]{1});
        BookScanner.Result result=BookScanner.scanDirectories(Arrays.asList(root,new File(root,"missing")),Collections.emptySet());
        assertTrue(result.books.isEmpty());
        assertEquals(1,result.inaccessible);
    }

    @Test public void doesNotFollowSymlinkOutsideSelectedFolder() throws Exception {
        File root=temp.newFolder("Books"),outside=temp.newFolder("Private");
        File secret=new File(outside,"secret.pdf");Files.write(secret.toPath(),new byte[]{1});
        Files.createSymbolicLink(new File(root,"wrong.pdf").toPath(),secret.toPath());
        BookScanner.Result result=BookScanner.scanDirectories(Collections.singletonList(root),Collections.singleton("pdf"));
        assertTrue(result.books.isEmpty());
        assertFalse(BookScanner.allowed(result,secret.getCanonicalFile()));
    }
}
