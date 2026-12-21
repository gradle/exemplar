package org.gradle.exemplar;

import org.gradle.exemplar.model.Sample;
import org.gradle.exemplar.test.runner.SampleModifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.platform.testkit.engine.EngineExecutionResults;
import org.junit.platform.testkit.engine.EngineTestKit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectDirectory;

class ExemplarTestEngineTest {

    @TempDir
    Path samplesDir;

    @TempDir
    Path workDir;

    @Test
    void passingCommand() throws IOException {
        writeSample("ok", "executable = echo\nargs = thing\nexpected-output-file = out.txt\n");
        Files.write(samplesDir.resolve("ok/out.txt"), "thing\n".getBytes());

        execute().testEvents().assertStatistics(s -> s.started(1).succeeded(1).failed(0));
    }

    @Test
    void unexpectedExitCodeIsReportedOnce() throws IOException {
        writeSample("fails", "executable = false\n");

        execute().testEvents().assertStatistics(s -> s.started(1).finished(1).failed(1));
    }

    @Test
    void unexpectedSuccessIsReportedOnce() throws IOException {
        writeSample("succeeds", "executable = true\nexpect-failure = true\n");

        execute().testEvents().assertStatistics(s -> s.started(1).finished(1).failed(1));
    }

    @Test
    void cdCommandIsFinished() throws IOException {
        writeSample("cd", "commands = [{executable = cd, args = sub}, {executable = ls, args = marker, expected-output-file = out.txt}]\n");
        Files.createDirectories(samplesDir.resolve("cd/sub"));
        Files.write(samplesDir.resolve("cd/sub/marker"), new byte[0]);
        Files.write(samplesDir.resolve("cd/out.txt"), "marker\n".getBytes());

        execute().testEvents().assertStatistics(s -> s.started(2).finished(2).succeeded(2));
    }

    @Test
    void repeatedCommandsGetDistinctTests() throws IOException {
        writeSample("repeat", "commands = [{executable = true}, {executable = true}]\n");

        execute().testEvents().assertStatistics(s -> s.started(2).succeeded(2));
    }

    @Test
    void invalidSampleFailsWithoutBreakingDiscovery() throws IOException {
        writeSample("broken", "this is { not valid\n");
        writeSample("ok", "executable = true\n");

        execute().testEvents().assertStatistics(s -> s.started(2).succeeded(1).failed(1));
    }

    @Test
    void sampleModifiersAreLoadedOncePerExecution() throws IOException {
        writeSample("a", "executable = true\n");
        writeSample("b", "executable = true\n");
        CountingModifier.calls.set(0);

        EngineTestKit.engine(ExemplarTestEngine.ENGINE_ID)
            .selectors(selectDirectory(samplesDir.toFile()))
            .configurationParameter("exemplar.tmpdir", workDir.resolve("run").toString())
            .configurationParameter("exemplar.sample.modifiers", CountingModifier.class.getName())
            .execute()
            .testEvents().assertStatistics(s -> s.succeeded(2));

        assertEquals(2, CountingModifier.calls.get());
    }

    public static class CountingModifier implements SampleModifier {
        static final AtomicInteger calls = new AtomicInteger();

        @Override
        public Sample modify(Sample sample) {
            calls.incrementAndGet();
            return sample;
        }
    }

    private EngineExecutionResults execute() {
        return EngineTestKit.engine(ExemplarTestEngine.ENGINE_ID)
            .selectors(selectDirectory(samplesDir.toFile()))
            .configurationParameter("exemplar.tmpdir", workDir.resolve("run").toString())
            .execute();
    }

    private void writeSample(String name, String conf) throws IOException {
        Path dir = Files.createDirectories(samplesDir.resolve(name));
        Files.write(dir.resolve(name + ".sample.conf"), conf.getBytes());
    }
}
