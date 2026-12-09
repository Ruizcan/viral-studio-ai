// Herramienta de desarrollo (no va en la APK): ejecuta en el PC el MISMO motor Chatterbox en Kotlin
// que la app (com.viralstudio.ai.voice.chatterbox) con ONNX Runtime de escritorio y el MISMO
// paquete de voz importable. Uso:
// ./gradlew -PvoiceProbe :tools:voice-probe:run --args="<carpeta-paquete> <salida.wav> <voz> <pasos> <hilos> <texto…>"
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    application
}

java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

sourceSets {
    main {
        kotlin {
            srcDir("../../app/src/main/java")
            include("com/viralstudio/ai/voice/chatterbox/**", "com/viralstudio/ai/voiceprobe/**")
            srcDir("src/main/kotlin")
        }
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("com.microsoft.onnxruntime:onnxruntime:1.32.0")
}

application { mainClass.set("com.viralstudio.ai.voiceprobe.ProbeKt") }
tasks.named<JavaExec>("run") { workingDir = rootDir; maxHeapSize = "3g" }
