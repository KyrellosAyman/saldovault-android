// Keep security fixes in the build-tool classpath; do not change the app's runtime
// dependency graph or native speech model pins as a side effect.
buildscript {
    configurations.configureEach {
        if (name == "classpath") {
            resolutionStrategy.eachDependency {
                val fixedBuildDependencies = mapOf(
                    "org.jdom:jdom2" to "2.0.6.1",
                    "com.google.protobuf:protobuf-java" to "3.25.5",
                    "com.google.protobuf:protobuf-kotlin" to "3.25.5",
                    "com.google.guava:guava" to "33.7.2-jre",
                    "org.bitbucket.b_c:jose4j" to "0.9.6",
                    "org.apache.commons:commons-compress" to "1.26.0",
                    "io.opentelemetry:opentelemetry-api" to "1.67.0",
                    "io.opentelemetry:opentelemetry-context" to "1.67.0",
                )
                fixedBuildDependencies["${requested.group}:${requested.name}"]?.let { patched ->
                    useVersion(patched)
                    because("Use the reviewed security-patched build-tool dependency")
                }
                if (requested.group == "org.bouncycastle" &&
                    requested.name.endsWith("-jdk18on")) {
                    useVersion("1.85")
                    because("Use the reviewed patched Bouncy Castle release")
                }
                if (requested.group == "io.netty" &&
                    requested.version?.startsWith("4.1.") == true) {
                    useVersion("4.1.137.Final")
                    because("Keep all Netty 4.1 build-tool modules on the same patched release")
                }
            }
        }
    }
}

plugins {
    id("com.android.application") version "8.13.2" apply false
    kotlin("android") version "2.2.20" apply false
    kotlin("jvm") version "2.2.20" apply false
    kotlin("kapt") version "2.2.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20" apply false
}
