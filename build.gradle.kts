plugins {
    kotlin("jvm") version "2.2.21"
    id("com.vanniktech.maven.publish") version "0.37.0"
    id("org.jetbrains.dokka") version "2.3.1"
}

group = "io.github.abdalrahmanalqaroot"
version = "0.1.0"

repositories {
    mavenCentral()
}

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

tasks.test {
    useJUnitPlatform()
}

mavenPublishing {
    publishToMavenCentral()
    if (providers.gradleProperty("signingInMemoryKey").isPresent || providers.gradleProperty("signing.gnupg.keyName").isPresent) {
        signAllPublications()
    }
    coordinates("io.github.abdalrahmanalqaroot", project.name, project.version.toString())
    pom {
        name.set(project.name)
        description.set("Unofficial Kotlin-native client for the Claude Code CLI: coroutines and Flow, typed messages, permission callbacks, hooks and in-process MCP tools.")
        url.set("https://github.com/AbdAlrahmanAlQaroot/kotlin-claude-agent-sdk")
        inceptionYear.set("2026")
        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("AbdAlrahmanAlQaroot")
                name.set("Abd Alrahman Qaroot")
                url.set("https://github.com/AbdAlrahmanAlQaroot")
            }
        }
        scm {
            url.set("https://github.com/AbdAlrahmanAlQaroot/kotlin-claude-agent-sdk")
            connection.set("scm:git:git://github.com/AbdAlrahmanAlQaroot/kotlin-claude-agent-sdk.git")
            developerConnection.set("scm:git:ssh://git@github.com/AbdAlrahmanAlQaroot/kotlin-claude-agent-sdk.git")
        }
    }
}
