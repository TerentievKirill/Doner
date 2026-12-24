package app.heartlab.pbcloudsync;

import android.os.Environment;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class BookScanner {
    static final class Result {
        final List<String> books = new ArrayList<>();
        int inaccessible;
    }

    static Result scan() throws IOException, InterruptedException {
        if (!Environment.isExternalStorageManager()) throw new IOException("Нет доступа к файлам");
        File root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        return scanDirectory(root);
    }

    static Result scanDirectory(File root) throws IOException, InterruptedException {
        String rootPath = root.getCanonicalPath();
        Result result = new Result();
        ArrayDeque<File> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            File dir = queue.removeFirst();
            String canonical = dir.getCanonicalPath();
            if (!canonical.equals(rootPath) && !canonical.startsWith(rootPath + File.separator)) continue;
            if (!visited.add(canonical)) continue;
            File[] children = dir.listFiles();
            if (children == null) { result.inaccessible++; continue; }
            for (File f : children) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                String path = f.getCanonicalPath();
                if (!path.startsWith(rootPath + File.separator)) continue;
                if (f.isDirectory()) queue.add(f);
                else if (f.isFile() && f.length() > 0 && isBook(f.getName())) {
                    result.books.add(path.substring(rootPath.length() + 1));
                }
            }
        }
        Collections.sort(result.books);
        return result;
    }

    static boolean isBook(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".fb2") || n.endsWith(".fb2.zip") || n.endsWith(".epub")
                || n.endsWith(".pdf") || n.endsWith(".djvu") || n.endsWith(".mobi")
                || n.endsWith(".azw3") || n.endsWith(".chm") || n.endsWith(".cbz")
                || n.endsWith(".cbr") || n.endsWith(".rtf") || n.endsWith(".djv")
                || n.endsWith(".azw") || n.endsWith(".prc") || n.endsWith(".pdb")
                || n.endsWith(".txt") || n.endsWith(".doc") || n.endsWith(".docx")
                || n.endsWith(".html") || n.endsWith(".htm") || n.endsWith(".epub3");
    }
}
