plugins {
    kotlin("jvm")
    id("com.vanniktech.maven.publish")
    id("org.jetbrains.dokka")
}

group = "io.github.abdalrahmanalqaroot"
version = rootProject.version

repositories {
    mavenCentral()
}

dependencies {
    api(project(":"))
    api(platform("org.springframework.boot:spring-boot-dependencies:4.2.0"))
    api("org.springframework.boot:spring-boot-autoconfigure")
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:4.2.0"))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation(kotlin("test"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    jvmToolchain(21)
    explicitApi()
}

tasks.test {
    useJUnitPlatform()
}

configurations.all {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin" &&
            (requested.name.startsWith("kotlin-stdlib") || requested.name.startsWith("kotlin-test") || requested.name == "kotlin-reflect")) {
            useVersion("2.2.21")
        }
    }
}

mavenPublishing {
    publishToMavenCentral()
    if (providers.gradleProperty("signingInMemoryKey").isPresent || providers.gradleProperty("signing.gnupg.keyName").isPresent) {
        signAllPublications()
    }
    coordinates("io.github.abdalrahmanalqaroot", project.name, project.version.toString())
    pom {
        name.set(project.name)
        description.set("Unofficial Spring Boot starter that auto-configures kotlin-claude-agent-sdk options and a session factory.")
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
