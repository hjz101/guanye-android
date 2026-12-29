buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // Override AGP 8.13.2 bundled R8 for full Kotlin 2.4 metadata support while keeping AGP 8.13 D8 compat
        classpath("com.android.tools:r8:9.2.41")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

subprojects {
    configurations.configureEach {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk7")
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8")
    }
    configurations.matching { it.name.contains("UnitTest", ignoreCase = true) }.configureEach {
        resolutionStrategy.dependencySubstitution {
            substitute(module("io.github.dokar3:quickjs-kt-android"))
                .using(module("io.github.dokar3:quickjs-kt-jvm:${rootProject.libs.versions.quickjsKt.get()}"))
                .because("Host JVM unit tests require quickjs-kt-jvm desktop JNI binaries instead of Android .so libs")
        }
    }
}
