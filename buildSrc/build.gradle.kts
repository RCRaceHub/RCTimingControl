plugins {
    `java-library`
}

repositories {
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    mavenCentral()
}

dependencies {
    implementation("org.flywaydb:flyway-core:13.15.0")
    implementation("org.xerial:sqlite-jdbc:3.55.0.0")
}
