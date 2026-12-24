import javax.inject.Inject
import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

abstract class BundleWebEngine : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal
    abstract val webDir: DirectoryProperty

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @get:Inject
    abstract val exec: ExecOperations

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun bundle() {
        val web = webDir.get()
        if (!web.dir("node_modules").asFile.isDirectory) {
            throw GradleException("Run npm ci --ignore-scripts in web first")
        }
        exec.exec {
            workingDir = web.asFile
            commandLine("npm", "run", "build:engine")
        }
        files.sync {
            from(web.dir("dist/engine"))
            into(assets.dir("wasl"))
        }
    }
}

val web = rootProject.layout.projectDirectory.dir("web")

val bundleWebEngine = tasks.register<BundleWebEngine>("bundleWebEngine") {
    webDir.set(web)
    sources.from(web.dir("src"), web.dir("pages"), web.dir("scripts"), web.file("package-lock.json"))
    assets.set(layout.buildDirectory.dir("generated/webEngine"))
}

android {
    namespace = "wasl.android"
    resourcePrefix = "wasl_"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 29
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        warningsAsErrors = true
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleWebEngine, BundleWebEngine::assets)
    }
}

kotlin {
    explicitApi()
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    api(project(":wasl-core"))
    api(platform(libs.compose.bom))
    api(libs.compose.foundation)
    api(libs.compose.material3)
    api(libs.activity.compose)
    implementation(libs.coroutines.android)
    implementation(libs.webkit)
    implementation(libs.browser)
    implementation(libs.tink.android)
    implementation(libs.lifecycle.runtime.compose)

    testImplementation(libs.kotlin.test.junit4)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.compose.ui.test.junit4)

    androidTestImplementation(libs.kotlin.test.junit4)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
