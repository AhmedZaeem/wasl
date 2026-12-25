# Installation

Wasl is not on Maven Central yet. You build it from its source once and publish it to the Maven repository on your computer. Your projects then use it like any other library.

## Publish the library to your computer

You need JDK 17 or newer, Node 22.18 or newer, and the Android SDK with platform 37.1.

1. Open a terminal in the `wasl` folder and install the packages of the web page:

    ```bash
    cd web
    npm ci --ignore-scripts
    cd ..
    ```

2. Write the path of your Android SDK in `local.properties`:

    ```properties
    sdk.dir=/home/you/Android/Sdk
    ```

3. Publish:

    ```bash
    ./gradlew publishToMavenLocal
    ```

The library is now in `~/.m2/repository/dev/wasl`. Only this step needs Node. The page is packed inside the library, so your projects do not need it.

To skip the build, download `wasl-0.1.0.zip` from the [releases page](https://github.com/AhmedZaeem/wasl/releases). Unpack it and use its `maven` folder in place of `mavenLocal()` below:

```kotlin title="settings.gradle.kts"
maven(url = "/home/you/wasl-0.1.0/maven")
```

## Add it to a project

1. Add `mavenLocal()` to the repositories:

    ```kotlin title="settings.gradle.kts"
    dependencyResolutionManagement {
        repositories {
            google()
            mavenCentral()
            mavenLocal()
        }
    }
    ```

2. Add the library to the module of your app:

    ```kotlin title="app/build.gradle.kts"
    dependencies {
        implementation("dev.wasl:wasl-android:0.1.0")
    }
    ```

3. Check these values in the same file. Compose itself asks for this `compileSdk`.

    ```kotlin title="app/build.gradle.kts"
    android {
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        defaultConfig {
            minSdk = 29
        }
        buildFeatures {
            compose = true
        }
    }
    ```

4. Use Kotlin 2.2 or newer. New projects from Android Studio already do.

You do not have to change your manifest. Wasl adds the `INTERNET` permission and what it needs to find TensorPass.

## Modules

| Module | What it has | When to use it |
| --- | --- | --- |
| `dev.wasl:wasl-android` | The wallet connection and the Compose screens. It includes `wasl-core` | In an Android app |
| `dev.wasl:wasl-core` | Tools, approvals, the chat and demo mode, in Kotlin for the JVM | In a module with no Android code, such as your tools and their tests |

## Next step

[Quickstart](quickstart.md) puts a chat on the screen.
