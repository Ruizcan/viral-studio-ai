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
