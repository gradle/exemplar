package org.gradle.exemplar;

import org.gradle.exemplar.executor.CliCommandExecutor;
import org.gradle.exemplar.executor.CommandExecutionResult;
import org.gradle.exemplar.executor.CommandExecutor;
import org.gradle.exemplar.executor.ExecutionMetadata;
import org.gradle.exemplar.model.Command;
import org.gradle.exemplar.model.InvalidSample;
import org.gradle.exemplar.model.Sample;
import org.gradle.exemplar.test.normalizer.OutputNormalizer;
import org.gradle.exemplar.test.verifier.AnyOrderLineSegmentedOutputVerifier;
import org.gradle.exemplar.test.verifier.OutputVerifier;
import org.gradle.exemplar.test.verifier.StrictOrderLineSegmentedOutputVerifier;
import org.junit.platform.commons.logging.Logger;
import org.junit.platform.commons.logging.LoggerFactory;
import org.junit.platform.engine.ConfigurationParameters;
import org.junit.platform.engine.DiscoverySelector;
import org.junit.platform.engine.EngineDiscoveryRequest;
import org.junit.platform.engine.EngineExecutionListener;
import org.junit.platform.engine.ExecutionRequest;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.TestEngine;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.reporting.ReportEntry;
import org.junit.platform.engine.support.descriptor.EngineDescriptor;
import org.junit.platform.engine.support.discovery.EngineDiscoveryRequestResolver;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class ExemplarTestEngine implements TestEngine {
    public static final Logger LOGGER = LoggerFactory.getLogger(ExemplarTestEngine.class);

    public static final List<String> SAFE_SYSTEM_PROPERTIES = Arrays.asList("file.separator", "java.home", "java.vendor", "java.version", "line.separator", "os.arch", "os.name", "os.version", "path.separator", "user.dir", "user.home", "user.name");
    public static final String ENGINE_ID = "exemplar";
    public static final String ENGINE_NAME = "Exemplar Test Engine";

    @Override
    public String getId() {
        return ENGINE_ID;
    }

    @Override
    public TestDescriptor discover(EngineDiscoveryRequest discoveryRequest, UniqueId uniqueId) {
        LOGGER.info(() -> {
            String selectorsMsg = discoveryRequest.getSelectorsByType(DiscoverySelector.class).stream()
                .map(Object::toString)
                .collect(Collectors.joining("\n\t", "\t", ""));
            return "Discovering tests with engine: " + uniqueId + " using selectors:\n" + selectorsMsg;
        });

        EngineDescriptor engineDescriptor = new EngineDescriptor(uniqueId, ENGINE_NAME);

        EngineDiscoveryRequestResolver.builder()
            .addSelectorResolver(new ExemplarTestResolver())
            .build()
            .resolve(discoveryRequest, engineDescriptor);

        return engineDescriptor;
    }

    @Override
    public void execute(ExecutionRequest executionRequest) {
        TestDescriptor root = executionRequest.getRootTestDescriptor();
        LOGGER.info(() -> "Executing tests with engine: " + root.getUniqueId());
        EngineExecutionListener listener = executionRequest.getEngineExecutionListener();
        listener.executionStarted(root);
        try {
            ConfigurationParameters parameters = executionRequest.getConfigurationParameters();
            ExemplarSamplePreparer preparer = ExemplarSamplePreparer.create(ExemplarWorkspace.create(parameters), parameters);
            List<OutputNormalizer> normalizers = ExemplarConfiguration.instances(parameters, ExemplarConfiguration.OUTPUT_NORMALIZERS, OutputNormalizer.class);
            for (TestDescriptor test : root.getChildren()) {
                if (test instanceof ExemplarSampleDescriptor) {
                    execute((ExemplarSampleDescriptor) test, preparer, normalizers, listener);
                } else {
                    throw new IllegalStateException("Cannot execute test: " + test + " of type: " + test.getClass().getName());
                }
            }
            listener.executionFinished(root, TestExecutionResult.successful());
        } catch (Throwable t) {
            listener.executionFinished(root, TestExecutionResult.failed(t));
        }
    }

    private void execute(ExemplarSampleDescriptor test, ExemplarSamplePreparer preparer, List<OutputNormalizer> normalizers, EngineExecutionListener listener) {
        listener.executionStarted(test);
        Sample sample = test.getSample();
        if (sample instanceof InvalidSample) {
            listener.executionFinished(test, TestExecutionResult.failed(((InvalidSample) sample).getException()));
            return;
        }
        try {
            Sample testSpecificSample = preparer.prepare(sample);
            File baseWorkingDir = testSpecificSample.getProjectDir();
            for (TestDescriptor child : test.getChildren()) {
                ExemplarCommandDescriptor childDescriptor = (ExemplarCommandDescriptor) child;
                listener.executionStarted(childDescriptor);
                try {
                    baseWorkingDir = execute(childDescriptor, testSpecificSample, baseWorkingDir, normalizers, listener);
                    listener.executionFinished(childDescriptor, TestExecutionResult.successful());
                } catch (Throwable t) {
                    listener.executionFinished(childDescriptor, TestExecutionResult.failed(t));
                }
            }
            listener.executionFinished(test, TestExecutionResult.successful());
        } catch (Throwable t) {
            listener.executionFinished(test, TestExecutionResult.failed(t));
        }
    }

    // Returns the base working directory for the following commands
    private File execute(ExemplarCommandDescriptor descriptor, Sample sample, File baseWorkingDir, List<OutputNormalizer> normalizers, EngineExecutionListener listener) throws IOException {
        Command command = descriptor.getCommand();
        // This should be some kind of plugable executor rather than hard-coded here
        if (command.getExecutable().equals("cd")) {
            return new File(baseWorkingDir, command.getArgs().get(0)).getCanonicalFile();
        }

        File workingDir = command.getExecutionSubdirectory() == null ? baseWorkingDir : new File(baseWorkingDir, command.getExecutionSubdirectory());
        CommandExecutionResult result = execute(getExecutionMetadata(sample.getProjectDir()), workingDir, command);
        listener.reportingEntryPublished(descriptor, ReportEntry.from("exitCode", String.valueOf(result.getExitCode())));
        if (result.getExitCode() != 0 && !command.isExpectFailure()) {
            throw new AssertionError(failureMessage("Expected sample invocation to succeed but it failed.", command, workingDir, result));
        } else if (result.getExitCode() == 0 && command.isExpectFailure()) {
            throw new AssertionError(failureMessage("Expected sample invocation to fail but it succeeded.", command, workingDir, result));
        }
        verifyOutput(command, result, normalizers);
        return baseWorkingDir;
    }

    private static String failureMessage(String summary, Command command, File workingDir, CommandExecutionResult result) {
        List<String> commandLine = new ArrayList<>();
        commandLine.add(command.getExecutable());
        commandLine.addAll(command.getFlags());
        commandLine.addAll(command.getArgs());
        return String.format("%s%nCommand was: '%s'%nWorking directory: '%s'%n[BEGIN OUTPUT]%n%s%n[END OUTPUT]%n",
            summary, String.join(" ", commandLine), workingDir.getAbsolutePath(), result.getOutput());
    }

    private static ExecutionMetadata getExecutionMetadata(File tempSampleOutputDir) {
        Map<String, String> systemProperties = new HashMap<>();
        for (String systemPropertyKey : SAFE_SYSTEM_PROPERTIES) {
            systemProperties.put(systemPropertyKey, System.getProperty(systemPropertyKey));
        }
        return new ExecutionMetadata(tempSampleOutputDir, systemProperties);
    }

    private CommandExecutionResult execute(ExecutionMetadata executionMetadata, File workingDir, Command command) {
        return selectExecutor(executionMetadata, workingDir, command).execute(command, executionMetadata);
    }

    protected CommandExecutor selectExecutor(ExecutionMetadata executionMetadata, File workingDir, Command command) {
        return new CliCommandExecutor(workingDir);
    }

    private static void verifyOutput(Command command, CommandExecutionResult executionResult, List<OutputNormalizer> normalizers) {
        if (command.getExpectedOutput() == null) {
            return;
        }

        String expectedOutput = command.getExpectedOutput();
        String actualOutput = executionResult.getOutput();

        for (OutputNormalizer normalizer : normalizers) {
            actualOutput = normalizer.normalize(actualOutput, executionResult.getExecutionMetadata());
        }

        OutputVerifier verifier = command.isAllowDisorderedOutput() ? new AnyOrderLineSegmentedOutputVerifier() : new StrictOrderLineSegmentedOutputVerifier();
        verifier.verify(expectedOutput, actualOutput, command.isAllowAdditionalOutput());
    }
}
