package org.gradle.exemplar;

import org.gradle.exemplar.model.Command;
import org.gradle.exemplar.model.InvalidSample;
import org.gradle.exemplar.model.Sample;
import org.junit.platform.engine.UniqueId;
import org.junit.platform.engine.support.descriptor.AbstractTestDescriptor;
import org.junit.platform.engine.support.descriptor.DirectorySource;

import java.io.File;
import java.util.List;

public final class ExemplarSampleDescriptor extends AbstractTestDescriptor {
    private final Sample sample;

    public ExemplarSampleDescriptor(UniqueId parentId, Sample sample) {
        super(
            uniqueId(parentId, sample),
            sample.getConfigFile() == null ? sample.getId() : sample.getConfigFile().getParentFile().getName(),
            sample.getProjectDir() == null ? null : DirectorySource.from(sample.getProjectDir()));
        this.sample = sample;
        defineTests(sample);
    }

    private void defineTests(Sample sample) {
        List<Command> commands = sample.getCommands();
        for (int i = 0; i < commands.size(); i++) {
            children.add(new ExemplarCommandDescriptor(this, i, commands.get(i)));
        }
    }

    private static UniqueId uniqueId(UniqueId parentId, Sample sample) {
        UniqueId id = sample.getConfigFile() == null ? parentId : parentId.append("testDefinitionFile", fileNameWithoutExtension(sample.getConfigFile()));
        return id.append("testDefinition", sample.getId());
    }

    private static String fileNameWithoutExtension(File file) {
        String name = file.getName();
        int i = name.indexOf(".sample.conf");
        if (i > 0) {
            return name.substring(0, i);
        }
        return name;
    }

    @Override
    public Type getType() {
        // Keeps the invalid sample from being pruned as an empty container
        return sample instanceof InvalidSample ? Type.TEST : Type.CONTAINER;
    }

    public Sample getSample() {
        return sample;
    }

    @Override
    public String toString() {
        return "Sample[file=" + (sample.getConfigFile() == null ? null : sample.getConfigFile().getName()) + ", name=" + sample.getId() + "]";
    }
}
