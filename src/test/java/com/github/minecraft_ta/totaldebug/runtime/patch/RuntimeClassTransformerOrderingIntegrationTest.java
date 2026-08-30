package com.github.minecraft_ta.totaldebug.runtime.patch;

import com.github.minecraft_ta.totaldebug.runtime.agent.EmbeddedRuntimeAgent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeClassTransformerOrderingIntegrationTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void capturesAfterJavaTransformersRegisteredBeforeAndAfterTheService() throws Exception {
        EmbeddedRuntimeAgent agent = EmbeddedRuntimeAgent.load();
        Path agentJar = Files.write(this.temporaryDirectory.resolve("totaldebug-agent.jar"), agent.jarBytes());
        String classpath = System.getProperty("totaldebug.testRuntimeClasspath");
        assertTrue(classpath != null && !classpath.isBlank(), "Gradle must provide the test runtime classpath");

        Process process = new ProcessBuilder(
                javaExecutable().toString(),
                "-javaagent:" + agentJar + "=protocol=1;sha256=" + agent.sha256(),
                "-cp",
                classpath,
                RuntimeClassTransformerOrderingProbe.class.getName()
        ).redirectErrorStream(true).start();

        boolean finished = process.waitFor(Duration.ofSeconds(30).toMillis(), TimeUnit.MILLISECONDS);
        if (!finished) {
            process.destroyForcibly();
        }
        String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);

        assertTrue(finished, "Ordering probe timed out. Output:\n" + output);
        assertEquals(0, process.exitValue(), "Ordering probe failed. Output:\n" + output);
        assertTrue(output.contains("TOTALDEBUG_TRANSFORMER_ORDER_OK"), output);
    }

    private static Path javaExecutable() {
        String executable = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows")
                ? "java.exe"
                : "java";
        return Path.of(System.getProperty("java.home"), "bin", executable);
    }
}
