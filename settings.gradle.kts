pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "ViralStudioAI"
include(":app")
include(":narrative-jvm")
// Herramienta de auditoría de la IA local en el PC (no forma parte de la app ni del CI):
// ./gradlew -PllmProbe :tools:llm-probe:run -PprobeJava=<java 25> --args="<modelo.litertlm> narrativo|medico <salida> <idea…>"
if (providers.gradleProperty("llmProbe").isPresent) include(":tools:llm-probe")
// Prueba del motor Chatterbox (Kotlin + ONNX Runtime) en el PC con el paquete de voz real:
// ./gradlew -PvoiceProbe :tools:voice-probe:run --args="<paquete> <salida.wav> <voz> <pasos> <hilos> <texto…>"
if (providers.gradleProperty("voiceProbe").isPresent) include(":tools:voice-probe")
