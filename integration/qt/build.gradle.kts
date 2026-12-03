plugins {
    kotlin("multiplatform") version "2.3.10"
    id("com.latenighthack.ktstrings")
}

group = "com.example.desktopproof"
version = "1.0.0"

kotlin {
    macosArm64()
    linuxX64()
    linuxArm64()
    // The JVM target only hosts the program that writes the Kotlin-resolved DesktopText cases for the C++ test.
    jvm {
        mainRun { mainClass.set("com.example.desktopproof.DesktopTextCasesKt") }
    }
    sourceSets.jvmMain {
        kotlin.srcDir("../shared/kotlin")
    }
}

ktstrings {
    // The same catalog as integration/apple; the shared cases live in ../shared/cases.json.
    catalogDirectory.set(layout.projectDirectory.dir("../apple/localization"))
    kotlinPackage.set("com.example.desktopproof")
    qt { enabled.set(true) }
}

// Resolves the shared cases with the generated Kotlin API and writes the DesktopText values the C++ test resolves.
tasks.register<JavaExec>("writeDesktopText") {
    group = "verification"
    description = "Write build/desktop-text.json from ../shared/cases.json"
    val jvm = kotlin.jvm()
    val compilation = jvm.compilations.getByName("main")
    dependsOn(compilation.compileTaskProvider)
    classpath(compilation.output.allOutputs, compilation.runtimeDependencyFiles)
    mainClass.set("com.example.desktopproof.DesktopTextCasesKt")
    args(
        layout.projectDirectory
            .file("../shared/cases.json")
            .asFile.path,
        layout.buildDirectory
            .file("desktop-text.json")
            .get()
            .asFile.path,
    )
}
