package org.gradle.exemplar;

import org.apache.commons.io.FileUtils;
import org.gradle.exemplar.model.Sample;
import org.gradle.exemplar.test.runner.SampleModifier;
import org.junit.platform.commons.logging.Logger;
import org.junit.platform.commons.logging.LoggerFactory;
import org.junit.platform.engine.ConfigurationParameters;

import java.io.File;
import java.io.IOException;
import java.util.List;

// Copies a sample into the workspace and applies the configured sample modifiers
final class ExemplarSamplePreparer {
    private static final Logger LOGGER = LoggerFactory.getLogger(ExemplarSamplePreparer.class);

    private final File workspace;
    private final List<SampleModifier> modifiers;

    ExemplarSamplePreparer(File workspace, List<SampleModifier> modifiers) {
        this.workspace = workspace;
        this.modifiers = modifiers;
    }

    static ExemplarSamplePreparer create(File workspace, ConfigurationParameters parameters) {
        return new ExemplarSamplePreparer(workspace, ExemplarConfiguration.instances(parameters, ExemplarConfiguration.SAMPLE_MODIFIERS, SampleModifier.class));
    }

    Sample prepare(Sample source) throws IOException {
        File projectDir = new File(workspace, source.getId());
        FileUtils.copyDirectory(source.getProjectDir(), projectDir);
        Sample sample = new Sample(source.getId(), projectDir, source.getCommands());
        for (SampleModifier modifier : modifiers) {
            LOGGER.debug(() -> "Modifier: " + modifier.getClass().getName());
            sample = modifier.modify(sample);
        }
        return sample;
    }
}
