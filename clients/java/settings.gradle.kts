// A build of its own, not part of the application's: this folder can move to another repository as it is, taking the
// two OpenAPI documents it reads (see ../README.md).
// Google's mirror of Maven Central is tried first: GitHub's runners are often rate limited (429) by Maven Central itself.
pluginManagement {
    repositories {
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        gradlePluginPortal()
    }
}

rootProject.name = "rctiming-client"
