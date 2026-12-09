// Keep security fixes in the build-tool classpath; do not change the app's runtime
// dependency graph or native speech model pins as a side effect.
buildscript {
    configurations.configureEach {
        if (name == "classpath") {
            resolutionStrategy.eachDependency {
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
