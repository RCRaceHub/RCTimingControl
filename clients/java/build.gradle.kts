import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    `java-library`
    id("org.openapi.generator") version "7.28.0"
}

group = "dev.monkeypatch.rctiming"
version = "0.1.0"

java {
    toolchain { languageVersion = JavaLanguageVersion.of(21) }
}

repositories {
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    mavenCentral()
}

// Needs a JDK 21 installed: no toolchain download is configured, so this folder builds the same anywhere it is moved to.
// Where the OpenAPI documents are. In this repository they are the committed contract snapshots; when this folder
// moves out, point these at copies of public.json and ext.json (or at a running server's /api/v1/openapi/... address).
val specDir = providers.gradleProperty("rctiming.specDir").orElse(layout.projectDirectory.dir("../../docs/openapi").asFile.path)

fun generator(name: String, spec: String, pkg: String) = tasks.register<GenerateTask>(name) {
    generatorName = "java"
    library.set("native")         // java.net.http, no extra HTTP library
    inputSpec = specDir.map { layout.projectDirectory.file("$it/$spec") }
    outputDir = layout.buildDirectory.dir("generated/$name")
    apiPackage = "$pkg.api"
    modelPackage = "$pkg.model"
    invokerPackage = "$pkg.invoker"
    configOptions = mapOf(
        "useJakartaEe" to "true",
        "openApiNullable" to "false",
        "dateLibrary" to "java8",
        "serializationLibrary" to "jackson",
        "hideGenerationTimestamp" to "true",
        "disallowAdditionalPropertiesIfNotPresent" to "false"
    )
    generateApiTests = false
    generateModelTests = false
    generateApiDocumentation = false
    generateModelDocumentation = false
}

val publicApi = generator("generatePublicApi", "public.json", "dev.monkeypatch.rctiming.client.pub")
val extApi = generator("generateExtApi", "ext.json", "dev.monkeypatch.rctiming.client.ext")

sourceSets.main {
    java.srcDir(layout.buildDirectory.dir("generated/generatePublicApi/src/main/java"))
    java.srcDir(layout.buildDirectory.dir("generated/generateExtApi/src/main/java"))
}
tasks.compileJava { dependsOn(publicApi, extApi) }

dependencies {
    api("com.fasterxml.jackson.core:jackson-databind:2.23.0")
    api("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:2.23.0")
    api("jakarta.annotation:jakarta.annotation-api:3.0.0")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test { useJUnitPlatform() }
