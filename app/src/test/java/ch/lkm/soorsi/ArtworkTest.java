package ch.lkm.soorsi;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.Test;

public class ArtworkTest {
    private static final String SKULL_SHA256 = "904b308f1fa9e0c4297d474d56eab7b7d1ee0133e91f71b32fcc48f5b1e224f3";

    @Test public void skullArtworkMatchesTheReviewedReproducibleBuild() throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of("src/main/res/drawable-nodpi/skull.png"));
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        assertEquals("run python3 tools/pixeltool.py text render and update this pin deliberately",
                SKULL_SHA256, digest);
    }
}
