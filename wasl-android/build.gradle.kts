import javax.inject.Inject
import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    `maven-publish`
}

abstract class BundleWebPage : DefaultTask() {
    @get:Input
    abstract val page: Property<String>

    @get:Input
    abstract val folder: Property<String>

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
            commandLine("npm", "run", "build:${page.get()}")
        }
        files.sync {
            from(web.dir("dist/${page.get()}"))
            into(assets.dir(folder.get()))
        }
    }
}

val web = rootProject.layout.projectDirectory.dir("web")

fun bundle(name: String, script: String, into: String) = tasks.register<BundleWebPage>(name) {
    page.set(script)
    folder.set(into)
    webDir.set(web)
    sources.from(web.dir("src"), web.dir("pages"), web.dir("scripts"), web.file("package-lock.json"))
    assets.set(layout.buildDirectory.dir("generated/$name"))
}

val bundleWebEngine = bundle("bundleWebEngine", script = "engine", into = "wasl")
val bundleLocalPage = bundle("bundleLocalPage", script = "local", into = "wasl-local")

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
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }

    lint {
        warningsAsErrors = true
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleWebEngine, BundleWebPage::assets)
        variant.sources.assets?.addGeneratedSourceDirectory(bundleLocalPage, BundleWebPage::assets)
    }
}

publishing {
    publications {
        register<MavenPublication>("release") {
            afterEvaluate { from(components["release"]) }
            pom {
                name = "wasl-android"
                description = "Compose chat screens and tools over TensorPass AI Connect"
                url = "https://github.com/AhmedZaeem/wasl"
                licenses {
                    license {
                        name = "Apache-2.0"
                        url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                    }
                }
            }
        }
    }
    repositories {
        maven {
            name = "folder"
            url = uri(rootProject.layout.buildDirectory.dir("repo"))
        }
    }
}

kotlin {
    explicitApi()
    coreLibrariesVersion = libs.versions.kotlin.consumer.get()
    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_3)
        apiVersion.set(KotlinVersion.KOTLIN_2_3)
        jvmTarget.set(JvmTarget.JVM_11)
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
