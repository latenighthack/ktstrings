plugins {
    kotlin("jvm")
    application
    id("com.vanniktech.maven.publish")
}

kotlin { jvmToolchain(17) }
application { mainClass.set("com.latenighthack.ktstrings.compiler.MainKt") }
dependencies {
    implementation("com.fasterxml.jackson.core:jackson-databind:2.19.2")
    implementation("com.ibm.icu:icu4j:78.3")
    testImplementation(kotlin("test"))
    testImplementation(project(":ktstrings"))
    testImplementation("org.jetbrains.kotlin:kotlin-compiler-embeddable:2.3.10")
    testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
}

val localeMatchingTable = rootProject.layout.projectDirectory.file("integration/shared/locale-matching.json")

tasks.test {
    useJUnitPlatform()
    inputs.file(localeMatchingTable)
}

// The locale-matching conformance table that the Kotlin, C++, C# and JavaScript tests share.
tasks.register<JavaExec>("generateLocaleMatchingTable") {
    group = "verification"
    description = "Rewrites integration/shared/locale-matching.json from the Kotlin LocaleSelection."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.latenighthack.ktstrings.compiler.LocaleMatchingTableKt")
    args(localeMatchingTable.asFile.path)
}

// Ship the Qt C++ resolver sources (ktstrings-qt/) inside the compiler jar; QtEmitter copies them next to its output.
tasks.processResources {
    val runtimeFiles = mutableListOf<String>()
    from(rootProject.layout.projectDirectory.dir("ktstrings-qt")) {
        include("CMakeLists.txt", "src/**")
        into("ktstrings-qt")
        eachFile { if (!isDirectory) runtimeFiles += path.removePrefix("ktstrings-qt/") }
    }
    doLast {
        val index = destinationDir.resolve("ktstrings-qt/files.txt")
        index.writeText(runtimeFiles.sorted().joinToString("\n", postfix = "\n"))
    }
}

// Generates Qt fixtures (a catalog's .ts files, C++ and plural table) for the ktstrings-qt Qt Test project.
tasks.register<JavaExec>("generateQtTestFixtures") {
    group = "verification"
    description = "Generates Qt .ts files, C++ and the ICU4J plural table into build/qt-fixtures."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.latenighthack.ktstrings.compiler.qt.QtFixturesKt")
    val out = layout.buildDirectory.dir("qt-fixtures")
    args(out.get().asFile.path)
    outputs.dir(out)
}

// Fixtures consumed by ktstrings-winui (C# tests): ICU4J plural table, resource-name parity list, generated .resw and .cs.
val generateWindowsTestFixtures by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Generates the fixtures read by the ktstrings-winui C# tests into ktstrings-winui/build/fixtures"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.latenighthack.ktstrings.compiler.windows.WindowsTestFixturesKt")
    val output = rootProject.layout.projectDirectory.dir("ktstrings-winui/build/fixtures")
    args(output.asFile.path)
    outputs.dir(output)
}
