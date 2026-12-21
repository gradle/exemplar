package org.gradle.exemplar;

import org.apache.commons.io.FileUtils;
import org.junit.platform.commons.logging.Logger;
import org.junit.platform.commons.logging.LoggerFactory;
import org.junit.platform.engine.ConfigurationParameters;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

final class ExemplarWorkspace {
    private static final Logger LOGGER = LoggerFactory.getLogger(ExemplarWorkspace.class);

    private ExemplarWorkspace() {
    }

    // A configured directory is emptied, otherwise a fresh temporary directory is used
    static File create(ConfigurationParameters parameters) {
        try {
            Optional<String> configured = parameters.get(ExemplarConfiguration.TMPDIR);
            Path path;
            if (configured.isPresent()) {
                File dir = new File(configured.get());
                if (dir.exists()) {
                    FileUtils.deleteDirectory(dir);
                }
                path = Files.createDirectories(dir.toPath());
            } else {
                path = Files.createTempDirectory("exemplar-");
            }
            LOGGER.info(() -> "Testing base directory: " + path.toAbsolutePath());
            return path.toFile();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create the Exemplar workspace", e);
        }
    }
}
