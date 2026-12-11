package app.gamenative.nor;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.zip.*;

final class Payload {
    static final String EXE = "NightofRevenge.exe";
    interface Asset { InputStream open() throws IOException; }

    static synchronized Path install(Path appData, Asset asset) throws IOException {
        Path destination = appData.resolve("CustomGames/Night of Revenge");
        if (Files.exists(destination)) {
            validate(destination);
            return destination;
        }
        // Stage outside scanner roots; never modify or delete an already-published game.
        Path stage = appData.resolve("nor-install.tmp");
        clearStage(stage);
        Files.createDirectory(stage);
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(asset.open()))) {
            int count = 0;
            long total = 0;
            byte[] buffer = new byte[131072];
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                String name = entry.getName();
                Path path = stage.resolve(name).normalize();
                if (++count > 100000 || name.length() > 1024 || path.getNameCount() - stage.getNameCount() > 64 ||
                        name.contains("\\") || name.contains(":") || !path.startsWith(stage) || path.equals(stage) ||
                        !stage.relativize(path).toString().equals(entry.isDirectory() ? name.substring(0, name.length()-1) : name)) {
                    throw new IOException("Invalid game archive entry");
                }
                if (entry.isDirectory()) {
                    if (zip.read() != -1) throw new IOException("Unexpected directory data");
                    Files.createDirectories(path);
                } else {
                    Files.createDirectories(path.getParent());
                    try (OutputStream out = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
                        for (int n; (n = zip.read(buffer)) != -1;) {
                            total += n;
                            if (total > (16L << 30)) throw new IOException("Game archive exceeds 16 GiB");
                            out.write(buffer, 0, n);
                        }
                    }
                }
            }
            validate(stage);
            Files.createDirectories(destination.getParent());
            Files.move(stage, destination, StandardCopyOption.ATOMIC_MOVE);
            return destination;
        } finally {
            clearStage(stage);
        }
    }

    private static void validate(Path root) throws IOException {
        if (!Files.isRegularFile(root.resolve(EXE)) || Files.size(root.resolve(EXE)) == 0 ||
                !Files.isDirectory(root.resolve("NightofRevenge_Data"))) {
            throw new IOException("Expected NightofRevenge.exe and NightofRevenge_Data at the archive root");
        }
    }

    private static void clearStage(Path stage) throws IOException {
        if (!Files.exists(stage, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(stage, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
