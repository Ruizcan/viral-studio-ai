plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.viralstudio.ai"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.viralstudio.ai"
        minSdk = 29
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Commit de la compilación (en CI) para el diagnóstico: permite elegir el mapping.txt correcto.
        buildConfigField("String", "GIT_SHA", "\"${System.getenv("GITHUB_SHA")?.take(10) ?: "local"}\"")
        buildConfigField("boolean", "MINIFIED", "false")
    }

    signingConfigs {
        getByName("debug") {
            // En CI: la clave de desarrollo persistente (caché o secreto). Nunca en el repositorio.
            System.getenv("VIRAL_DEV_KEYSTORE")?.takeIf { file(it).isFile }?.let { storeFile = file(it) }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Firmado con la clave de depuración local para obtener una APK instalable
            // sin almacenar secretos en el repositorio. NO apta para Google Play.
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("boolean", "MINIFIED", "true")
        }
        // Diagnóstico: igual que release (mismo applicationId y firma: se instala ENCIMA sin perder
        // modelos ni proyectos) pero sin R8, para descartar fallos causados por la ofuscación.
        create("diagnostic") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            versionNameSuffix = "-sin-ofuscar"
            matchingFallbacks += "release"
            buildConfigField("boolean", "MINIFIED", "false")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = false
        // Robolectric necesita los recursos y el manifiesto fusionado.
        unitTests.isIncludeAndroidResources = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // La IA local (LiteRT-LM) sólo se usa en teléfonos arm64: no se empaquetan sus
        // bibliotecas x86_64 (~12 MB) que sólo servirían en emuladores.
        jniLibs.excludes += "lib/x86_64/**"
        jniLibs.excludes += "lib/x86/**"
        // ONNX Runtime (voz Chatterbox) sólo en arm64: el modelo no es viable en teléfonos de 32 bits
        // y su biblioteca armeabi-v7a sumaría 26 MB a la APK.
        jniLibs.excludes += "lib/armeabi-v7a/libonnxruntime*.so"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Runtime de Android 15 para Robolectric resuelto por Gradle (con caché) en lugar de que
// Robolectric lo descargue durante las pruebas: evita fallos por límite de peticiones.
val robolectricRuntime: Configuration by configurations.creating
// -ProbolectricJarsDir=<dir> usa un runtime ya descargado (scripts/fetch-robolectric-runtime.sh)
// en entornos donde el proxy limita las descargas de Gradle.
val prefetchedRobolectricDir = providers.gradleProperty("robolectricJarsDir").orNull
val robolectricJarsDir = prefetchedRobolectricDir?.let { File(it) }
    ?: layout.buildDirectory.dir("robolectric-jars").get().asFile
val copyRobolectricRuntime by tasks.registering(Copy::class) {
    enabled = prefetchedRobolectricDir == null
    from(robolectricRuntime)
    into(robolectricJarsDir)
}
tasks.withType<Test>().configureEach {
    dependsOn(copyRobolectricRuntime)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricJarsDir.absolutePath)
    // Las composiciones y proyectos de ejemplo son datos de las pruebas: si cambian, las
    // pruebas deben volver a ejecutarse (antes Gradle las daba por "al día").
    inputs.dir(rootProject.file("skills/viral-studio-3d/compositions")).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("composiciones")
    inputs.dir(rootProject.file("skills/viral-studio-3d/examples")).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("ejemplos")
    // Opciones de la exportación de vistas previas (-Ppreview.library=histologia, etc.)
    listOf("preview.every", "preview.project", "preview.quality", "preview.library", "preview.file", "ui.shots", "composition.export", "preview.range").forEach { k ->
        providers.gradleProperty(k).orNull?.let { systemProperty(k, it) }
    }
}

dependencies {
    robolectricRuntime("org.robolectric:android-all-instrumented:15-robolectric-13954326-i7")
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // IA local en el dispositivo (Apache-2.0). El modelo .litertlm NO va en la APK: el usuario
    // lo importa desde su almacenamiento (docs/LOCAL_LLM.md).
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.20.1")
    // Voz Chatterbox LATAM local (MIT). ONNX Runtime (MIT); el paquete de voz NO va en la APK.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core:1.7.0")
    // Capturas de la interfaz en JVM (Robolectric con gráficos nativos), sólo con -Pui.shots=true.
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
