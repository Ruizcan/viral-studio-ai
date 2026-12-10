// Módulo JVM puro: compila el motor narrativo de la app (mismas fuentes, sin copiarlas) y lo
// verifica con Java2D. Garantiza que `narrative` y `core` no dependen de Android y permite
// renderizar frames de verificación en CI sin dispositivo.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

sourceSets {
    main {
        kotlin {
            srcDir("../app/src/main/java")
            include("com/viralstudio/ai/narrative/**", "com/viralstudio/ai/core/**", "com/viralstudio/ai/audio/**")
        }
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    workingDir = rootDir.resolve("app")
    systemProperty("java.awt.headless", "true")
    providers.gradleProperty("referenciaVoz").orNull?.let { systemProperty("referencia.voz", it) }
    providers.gradleProperty("referenciaJson").orNull?.let { systemProperty("referencia.json", it) }
    providers.gradleProperty("produccionesDir").orNull?.let { systemProperty("producciones.dir", it) }
    providers.gradleProperty("divisionVerdad").orNull?.let { systemProperty("division.verdad", it) }
    maxHeapSize = "1g"
    outputs.upToDateWhen { false }
}
