// Herramienta de desarrollo (no va en la APK): ejecuta en el PC el MISMO modelo .litertlm y las
// MISMAS instrucciones y compiladores que la app (LiteRT-LM JVM, misma versión) para auditar qué
// devuelve la IA local. Uso (Java 25 para LiteRT-LM JVM):
// ./gradlew -PllmProbe :tools:llm-probe:run -PprobeJava=/usr/lib/jvm/java-25-openjdk-amd64/bin/java \
//   --args="<modelo.litertlm> narrativo|medico <carpeta-salida> <idea con_guiones_bajos>…"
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
            include("com/viralstudio/ai/narrative/**", "com/viralstudio/ai/core/**", "com/viralstudio/ai/audio/**",
                "com/viralstudio/ai/generator/**", "com/viralstudio/ai/engine/project/**", "com/viralstudio/ai/engine/scene/**",
                "com/viralstudio/ai/engine/mesh/**", "com/viralstudio/ai/engine/gltf/**", "com/viralstudio/ai/skills/**", "com/viralstudio/ai/probe/**")
            srcDir("src/main/kotlin")
        }
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("com.google.ai.edge.litertlm:litertlm-jvm:0.20.1")
}

application { mainClass.set("com.viralstudio.ai.probe.ProbeKt") }
// LiteRT-LM JVM está compilado para Java 25: -PprobeJava=/ruta/a/java25/bin/java
tasks.named<JavaExec>("run") {
    workingDir = rootDir.resolve("app"); maxHeapSize = "2g"
    providers.gradleProperty("probeJava").orNull?.let { executable = it }
    standardInput = System.`in`
}
