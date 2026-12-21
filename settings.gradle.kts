plugins {
    id("com.gradle.develocity") version "4.6.2"
    id("io.github.gradle.develocity-conventions-plugin") version "0.16.0"
    id("com.autonomousapps.build-health").version("3.21.0")
}

rootProject.name = "exemplar"

include("samples-discovery")
include("samples-check")
include("samples-junit-engine")
include("docs")
