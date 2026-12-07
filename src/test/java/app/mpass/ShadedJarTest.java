package app.mpass;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShadedJarTest {
    @TempDir Path dir;

    @Test void standaloneJarIncludesManifestAndCryptoDependency() throws Exception {
        File jar = new File(System.getProperty("mpass.shadedJar"));
        assertTrue(jar.isFile(), "Shaded JAR must be built before tests");
        try (JarFile file = new JarFile(jar)) {
            assertEquals("app.mpass.Main", file.getManifest().getMainAttributes().getValue("Main-Class"));
            assertEquals("true", file.getManifest().getMainAttributes().getValue("Multi-Release"));
            assertNotNull(file.getJarEntry("org/bouncycastle/crypto/generators/Argon2BytesGenerator.class"));
            try (var in = new java.io.DataInputStream(file.getInputStream(file.getJarEntry("app/mpass/Main.class")))) {
                assertEquals(0xCAFEBABE, in.readInt());
                in.readUnsignedShort(); // minor class-file version
                assertEquals(61, in.readUnsignedShort(), "Application classes must target Java 17");
            }
        }
        String testClasses = ShadedJarProbe.class.getProtectionDomain().getCodeSource().getLocation().toURI().getPath();
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", jar.getAbsolutePath() + File.pathSeparator + testClasses,
                ShadedJarProbe.class.getName(), dir.resolve("probe.vault").toString())
                .redirectErrorStream(true).start();
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            fail("Shaded JAR probe timed out");
        }
        assertEquals(0, process.exitValue(), new String(process.getInputStream().readAllBytes()));
    }
}
