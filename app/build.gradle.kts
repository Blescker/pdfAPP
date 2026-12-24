import com.android.build.api.artifact.SingleArtifact
import java.time.Duration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "pe.blesscker.lector"
    compileSdk {
        version = release(36) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "pe.blesscker.lector"
        minSdk = 28
        targetSdk = 36
        versionCode = 11
        versionName = "1.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Hasta tener llave propia, la release se firma con la llave debug para poder instalarla.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            it.timeout = Duration.ofMinutes(4)
        }
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

/**
 * Regla 1 y 3 de CLAUDE.md: revisa el Manifest combinado (el que de verdad va en el APK, con lo que
 * metan las librerías) y falla si aparece un permiso que no esté en la lista permitida.
 */
abstract class VerifyPermissionsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val applicationId: Property<String>

    @TaskAction
    fun verify() {
        val text = mergedManifest.get().asFile.readText()
        val used = Regex("""<uses-permission(?:-sdk-23)?\s[^>]*android:name="([^"]+)"""")
            .findAll(text).map { it.groupValues[1] }.toSet()
        val allowed = setOf(
            "android.permission.CAMERA",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
            // Lo agrega androidx.core para receptores no exportados; es interno de la app.
            "${applicationId.get()}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
        val forbidden = used - allowed
        if (forbidden.isNotEmpty()) {
            throw GradleException(
                "El Manifest combinado tiene permisos no permitidos: $forbidden\n" +
                    "Archivo: ${mergedManifest.get().asFile}"
            )
        }
        logger.lifecycle("Permisos del Manifest combinado OK: ${used.ifEmpty { setOf("ninguno") }}")
    }
}

androidComponents {
    onVariants { variant ->
        val cap = variant.name.replaceFirstChar { it.uppercase() }
        val check = tasks.register<VerifyPermissionsTask>("verify${cap}Permissions") {
            group = "verification"
            description = "Falla si el Manifest combinado de ${variant.name} pide internet u otro permiso no permitido."
            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            applicationId.set(variant.applicationId)
        }
        tasks.matching { it.name == "assemble$cap" || it.name == "test${cap}UnitTest" }
            .configureEach { dependsOn(check) }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.navigation)
    implementation(libs.androidx.datastore)
    implementation(libs.pdfbox.android)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.tooling.preview)
    implementation(libs.coroutines.android)
    implementation(libs.pdf.viewer)
    implementation(libs.pdf.document.service)

    debugImplementation(libs.compose.tooling)
    debugImplementation(libs.compose.test.manifest)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.compose.test.junit4)
}
