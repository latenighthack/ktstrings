package com.latenighthack.ktstrings.gradle

import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

/**
 * Non-Apple Kotlin/Native targets (linuxX64, linuxArm64, mingwX64, ...) only need the generated Kotlin in
 * `commonMain`, which [KtstringsPlugin] already adds as a source directory. They get no helper, cinterop or
 * XCFramework tasks; the Qt and Windows resources are collected by `collectKtstringsQt` and
 * `collectKtstringsWindows` for the host application's build. This only makes the dependency on generation
 * explicit for their compile tasks, which are not `KotlinCompile` tasks.
 */
internal fun configureDesktopNative(
    project: Project,
    generation: TaskProvider<GenerateKtstringsTask>,
) {
    project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
        val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
        kotlin.targets.withType(KotlinNativeTarget::class.java).configureEach { target ->
            if (target.konanTarget.family.isAppleFamily) return@configureEach

            target.compilations.configureEach { compilation ->
                compilation.compileTaskProvider.configure { it.dependsOn(generation) }
            }
        }
    }
}
