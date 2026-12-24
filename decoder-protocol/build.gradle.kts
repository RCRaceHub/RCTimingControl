plugins {
    java
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
    mavenCentral()
}

dependencies {
    implementation("io.netty:netty-all:4.2.22.Final")
    implementation("org.slf4j:slf4j-api:2.0.20")
    // Pure Java ZeroMQ (MPL-2.0) for the OpenStint decoder's pub-sub stream; no native library
    implementation("org.zeromq:jeromq:0.6.0")

    testRuntimeOnly("ch.qos.logback:logback-classic:1.6.10")
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
    testImplementation("org.assertj:assertj-core:3.27.7")
}

tasks.test {
    useJUnitPlatform()
}
