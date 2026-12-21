package de.tiktak.grocman.testsupport;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Creates a link to a directory for tests of link handling: a symbolic link where the user may create one (Linux,
 * CI), else on Windows a directory junction, which needs no privilege and which {@link Path#toRealPath} resolves the
 * same way.
 */
public final class DirectoryLinks {

    private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows");

    private DirectoryLinks() {
    }

    /** Creates {@code link} pointing to the existing directory {@code target}. */
    public static void create(Path link, Path target) throws IOException, InterruptedException {
        try {
            Files.createSymbolicLink(link, target.toAbsolutePath());
        } catch (FileSystemException notPermitted) {
            if (!WINDOWS) {
                throw notPermitted;
            }
            createJunction(link, target);
        }
    }

    private static void createJunction(Path link, Path target) throws IOException, InterruptedException {
        Process process = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toAbsolutePath().toString(),
                target.toAbsolutePath().toString()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), Charset.defaultCharset());
        if (process.waitFor() != 0 || !Files.isDirectory(link)) {
            throw new IOException("could not create a junction " + link + ": " + output);
        }
    }
}
