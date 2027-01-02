import java.util.Properties
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.sleetweather.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.sleetweather.app"
        minSdk = 33
        targetSdk = 37
        versionCode = 34
        versionName = "1.11.1"
        // Not a test suite: reports HDR on a real display, see HdrCheck
        testInstrumentationRunner = "com.sleetweather.app.HdrCheck"
    }

    // The key of the published app lies outside the repository: -PreleaseKey=<path of a properties file>
    // with storeFile, storePassword, keyAlias and keyPassword
    val releaseKey = providers.gradleProperty("releaseKey").orNull?.let { path ->
        val key = Properties().apply { file(path).inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = file(key.getProperty("storeFile"))
            storePassword = key.getProperty("storePassword")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("keyPassword")
        }
    }

    buildTypes {
        // Display Lab is a tool for development. Speed is measured on release builds, which can ask for it
        val labInRelease = providers.gradleProperty("displayLab").map { it.toBoolean() }.getOrElse(false)
        debug {
            buildConfigField("boolean", "HAS_DISPLAY_LAB", "true")
        }
        release {
            // Not for the size alone: a phone runs a fresh install without compiling it, and code that R8
            // has shrunk and inlined gets the first screens done in far less of that slow time
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // A build for one's own phone, installable as it comes, is signed with the debug key
            signingConfig = if (labInRelease && releaseKey == null) signingConfigs.getByName("debug") else releaseKey
            buildConfigField("boolean", "HAS_DISPLAY_LAB", "$labInRelease")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        generateLocaleConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

// GitHub builds include background location for My Location widgets; the first Play build can leave it out
val hasBackgroundLocation = providers.gradleProperty("backgroundLocation").map { it.toBoolean() }.getOrElse(true)
if (hasBackgroundLocation) {
    androidComponents {
        onVariants { variant ->
            variant.sources.manifests.addStaticManifestFile("src/backgroundLocation/AndroidManifest.xml")
        }
    }
}

/** Hands the tests the libraries of a release, which the Licenses & Credits page is held against. */
class ShippedLibraries(@get:Input val names: Provider<String>) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Dsleet.shipped=${names.get()}")

    companion object {
        /** group:name of every module under [root]; this repository's own projects and BOMs are none. */
        fun of(root: ResolvedComponentResult): String {
            val seen = mutableSetOf<ResolvedComponentResult>()
            val queue = ArrayDeque(listOf(root))
            while (queue.isNotEmpty()) {
                val component = queue.removeFirst()
                if (!seen.add(component)) continue
                component.dependencies.filterIsInstance<ResolvedDependencyResult>()
                    .filterNot { it.isConstraint }
                    .forEach { queue.add(it.selected) }
            }
            return seen.mapNotNull { it.id as? ModuleComponentIdentifier }
                .filterNot { it.module.endsWith("-bom") }
                .map { "${it.group}:${it.module}" }
                .sorted()
                .joinToString(",")
        }
    }
}

tasks.withType<Test>().configureEach {
    val release = configurations.named("releaseRuntimeClasspath")
        .flatMap { it.incoming.resolutionResult.rootComponent }
    jvmArgumentProviders.add(ShippedLibraries(release.map(ShippedLibraries::of)))
    inputs.files(rootProject.file("LICENSE"), rootProject.file("core/designsystem/src/main"))
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:shaders"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.work.runtime)

    testImplementation(libs.junit)
}
