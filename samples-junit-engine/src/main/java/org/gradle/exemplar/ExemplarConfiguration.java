package org.gradle.exemplar;

import org.junit.platform.engine.ConfigurationParameters;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class ExemplarConfiguration {
    static final String TMPDIR = "exemplar.tmpdir";
    static final String SAMPLE_MODIFIERS = "exemplar.sample.modifiers";
    static final String OUTPUT_NORMALIZERS = "exemplar.output.normalizers";

    private ExemplarConfiguration() {
    }

    // Instantiates the comma-separated class names of the given parameter
    static <T> List<T> instances(ConfigurationParameters parameters, String name, Class<T> type) {
        List<T> instances = new ArrayList<>();
        Optional<String> value = parameters.get(name);
        if (!value.isPresent()) {
            return instances;
        }
        for (String className : value.get().split(",")) {
            if (!className.trim().isEmpty()) {
                instances.add(newInstance(className.trim(), type));
            }
        }
        return instances;
    }

    private static <T> T newInstance(String className, Class<T> type) {
        try {
            return type.cast(Class.forName(className).getConstructor().newInstance());
        } catch (ReflectiveOperationException | ClassCastException e) {
            throw new RuntimeException("Could not instantiate " + type.getSimpleName() + ": " + className, e);
        }
    }
}
