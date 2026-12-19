package _dev.test;

import dev.jeka.core.api.system.JkLocator;
import dev.jeka.core.api.system.JkOs;
import dev.jeka.core.api.file.JkPathTree;
import dev.jeka.core.api.system.JkProcResult;
import dev.jeka.core.api.system.JkProcess;
import dev.jeka.plugins.pitest.PitestKBean;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests the 'pitest' KBean. The tests running PIT run the 'jeka' script of the repo on 'samples/sample-1',
 * which uses the plugin classes compiled by the build: they need the network and are run only when
 * the JEKA_RUN_SLOW_TEST environment variable is 'true'.
 */
class PitestKBeanTest {

    private static Path repoDir;

    private static Path sampleDir;

    @TempDir
    Path tempDir;

    @BeforeAll
    static void beforeAll() throws Exception {
        // Classes are compiled in '<repo>/.jeka-work/jeka-src-classes'
        Path classDir = Paths.get(PitestKBean.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        repoDir = classDir.getParent().getParent();
        sampleDir = repoDir.resolve("samples/sample-1");
        assertTrue(Files.exists(sampleDir.resolve("jeka.properties")), "Sample not found in " + sampleDir);
    }

    @Test
    void defaultGlobs_commonPackage_returnsBasePackageGlob() throws Exception {
        touch("org/example/app/Main.class", "org/example/app/Main$Inner.class", "org/example/util/Strings.class",
                "module-info.class", "org/example/package-info.class");

        assertEquals("org.example.*", defaultGlobs(tempDir));
    }

    @Test
    void defaultGlobs_singlePackage_returnsThatPackageGlob() throws Exception {
        touch("org/example/calc/Calculator.class");

        assertEquals("org.example.calc.*", defaultGlobs(tempDir));
    }

    @Test
    void defaultGlobs_noCommonPackage_returnsGlobPerTopLevelPackageOrClass() throws Exception {
        touch("org/example/Main.class", "com/acme/Lib.class", "Tool.class", "Tool$1.class");

        assertEquals("Tool*,com.*,org.*", defaultGlobs(tempDir));
    }

    @Test
    void defaultGlobs_noClass_fails() {
        InvocationTargetException e = assertThrows(InvocationTargetException.class, () -> defaultGlobs(tempDir));
        assertTrue(e.getCause().getMessage().contains("No compiled"), e.getCause().getMessage());
    }

    @Test
    void doc_listsFieldsAndRun() {
        assumeFalse(JkOs.isWindows(), "Runs the 'jeka' shell script");

        JkProcResult result = jeka("pitest: --doc");

        String output = output(result);
        assertEquals(0, result.getExitCode(), output);
        assertTrue(output.contains("Mutation testing with PIT"), output);
        assertTrue(output.contains("mutationThreshold"), output);
        assertTrue(output.contains("run"), output);
    }

    @Test
    void run_sample_producesHtmlReport() {
        assumeSlowTests();
        JkPathTree.of(sampleDir.resolve("jeka-output/pitest")).deleteRoot();

        JkProcResult result = jeka("pitest: run");

        String output = output(result);
        assertEquals(0, result.getExitCode(), output);
        assertTrue(output.contains("Target classes: org.example.calc.*"), output);
        assertTrue(output.contains("Generated 8 mutations Killed 6 (75%)"), output);
        assertTrue(Files.exists(sampleDir.resolve("jeka-output/pitest/index.html")), "No HTML report");
        assertTrue(Files.exists(sampleDir.resolve("jeka-output/pitest/mutations.xml")), "No XML report");
    }

    @Test
    void run_thresholdNotMet_fails() {
        assumeSlowTests();

        JkProcResult result = jeka("pitest: run mutationThreshold=100");

        String output = output(result);
        assertNotEquals(0, result.getExitCode(), output);
        assertTrue(output.contains("Mutation score of 75 is below threshold of 100"), output);
        assertTrue(output.contains("PIT failed with exit code"), output);
    }

    private void touch(String... relativePaths) throws IOException {
        for (String relativePath : relativePaths) {
            Path file = tempDir.resolve(relativePath);
            Files.createDirectories(file.getParent());
            Files.writeString(file, "");
        }
    }

    private static String defaultGlobs(Path classDir) throws Exception {
        Method method = PitestKBean.class.getDeclaredMethod("defaultGlobs", Path.class, String.class);
        method.setAccessible(true);
        return (String) method.invoke(null, classDir, "main");
    }

    private static void assumeSlowTests() {
        assumeFalse(JkOs.isWindows(), "Runs the 'jeka' shell script");
        assumeTrue("true".equals(System.getenv("JEKA_RUN_SLOW_TEST")),
                "Needs the network: set JEKA_RUN_SLOW_TEST=true to run");
    }

    private static JkProcResult jeka(String cmdLine) {
        return JkProcess.of(repoDir.resolve("jeka").toString())
                .setWorkingDir(sampleDir)
                .addParamsAsCmdLine(cmdLine)
                .addParams("--stacktrace")
                // The JeKa running these tests, rather than the version of the sample's jeka.properties
                .addEnv("jeka.distrib.location", JkLocator.getJekaJarPath().getParent().toString())
                .setDestroyAtJvmShutdown(true)
                .setLogCommand(false)
                .setCollectStdout(true)
                .setCollectStderr(true)
                .setFailOnError(false)
                .exec();
    }

    private static String output(JkProcResult result) {
        return result.getStdoutAsString() + result.getStderrAsString();
    }

}
