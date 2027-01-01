import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val appVersion = "0.1.0"

/** The icon set of the website (Lucide, ISC licence), taken from Maven Central at build time. */
val lucide: Configuration by configurations.creating { isTransitive = false }

abstract class LucideAsset : DefaultTask() {
    @get:InputFiles abstract val jar: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val out = StringBuilder()
        ZipFile(jar.singleFile).use { zip ->
            val icons = zip.entries().asSequence()
                .filter { it.name.contains("/icons/") && it.name.endsWith(".svg") }
                .sortedBy { it.name }.toList()
            check(icons.size > 1000) { "Lucide: only ${icons.size} icons found" }
            for (e in icons) {
                val svg = zip.getInputStream(e).bufferedReader().readText()
                val body = svg.substring(svg.indexOf('>', svg.indexOf("<svg")) + 1, svg.lastIndexOf("</svg>"))
                    .replace(Regex("\\s+"), " ").trim()
                out.append(e.name.substringAfterLast('/').removeSuffix(".svg")).append('\t').append(body).append('\n')
            }
        }
        val dir = outputDir.get().asFile
        dir.mkdirs()
        File(dir, "lucide.txt").writeText(out.toString())
    }
}

val lucideAsset = tasks.register<LucideAsset>("lucideAsset") {
    jar.from(lucide)
}

android {
    namespace = "com.deutschklinik.app"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.deutschklinik.app"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = appVersion
        buildConfigField("boolean", "LIV_VISUAL_PRACTICE", (providers.gradleProperty("livVisualPractice").orNull == "true").toString())
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        androidResources.localeFilters += listOf("en", "de")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.maxHeapSize = "1g" }
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/*.kotlin_module", "DebugProbesKt.bin")
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        checkDependencies = false
        // Texts come from the site's own two-language table (UiLang.t), not from strings.xml.
        disable += setOf("HardcodedText", "SetTextI18n", "GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(lucideAsset, LucideAsset::outputDir)
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        optIn.addAll(
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "kotlinx.serialization.ExperimentalSerializationApi",
        )
    }
}

dependencies {
    lucide(libs.lucide.static)

    implementation(project(":core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.core.ktx)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.work.runtime)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.rive)
    implementation(libs.quickjs)
    implementation(libs.androidsvg)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    debugImplementation(libs.compose.ui.test.manifest)
}
