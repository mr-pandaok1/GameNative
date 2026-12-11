package app.gamenative.nor;

import java.io.*;
import java.nio.file.*;
import java.util.zip.*;

/** Host-side check using only synthetic entries. Run with java -ea. */
public class PayloadCheck {
    private static InputStream archive(String... names) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(1);
                zip.closeEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args[0]);
        for (String invalid : new String[]{"../escaped", "/absolute", "a\\b", "C:/test", "no-game"}) {
            try {
                Payload.install(root, () -> archive(invalid));
                throw new AssertionError("Accepted " + invalid);
            } catch (IOException expected) {
                assert !Files.exists(root.resolve("CustomGames/Night of Revenge"));
                assert !Files.exists(root.resolve("escaped"));
            }
        }
        Path game = Payload.install(root, () -> archive("NightofRevenge.exe", "NightofRevenge_Data/game.dat"));
        Files.write(game.resolve("save"), new byte[]{42});
        Payload.install(root, () -> { throw new AssertionError("Reinstalled existing game"); });
        assert Files.readAllBytes(game.resolve("save"))[0] == 42;
        System.out.println("Payload extraction, rejection, retry and save preservation passed");
    }
}
