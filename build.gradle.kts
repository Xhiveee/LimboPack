plugins {
    id("java")
    id("java-library")
    id("eclipse")
    alias(libs.plugins.shadow)
    alias(libs.plugins.run.velocity)
}

group = "com.xhiveee"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly(libs.velocity.api)
    annotationProcessor(libs.velocity.api)

    compileOnly("net.kyori:adventure-nbt:4.25.0")
    compileOnly("org.checkerframework:checker-qual:3.12.0")

    implementation(libs.bcrypt)
    implementation(libs.snakeyaml)
    implementation(libs.hikaricp)
    implementation(libs.sqlite.jdbc)
    implementation(libs.mysql.connector)
    implementation(libs.postgresql)

    testImplementation(libs.velocity.api)
    testImplementation(platform("org.junit:junit-bom:5.10.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation(libs.sqlite.jdbc)
    testImplementation(libs.snakeyaml)
    testImplementation(libs.bcrypt)
}

tasks {
    test {
        useJUnitPlatform()
    }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

sourceSets {
    val limboapi = create("limboapi") {
        val path1 = file("examples/LimboAPI-26.2/api/src/main/java")
        val path2 = file("../Velocity/examples/LimboAPI-26.2/api/src/main/java")
        val limboSrc = if (path1.exists()) path1 else path2
        java.srcDir(limboSrc)
        compileClasspath += sourceSets["main"].compileClasspath
    }

    main {
        compileClasspath += limboapi.output
    }

    test {
        compileClasspath += limboapi.output
        runtimeClasspath += limboapi.output
    }
}

tasks {
    build {
        dependsOn(shadowJar)
    }

    named<JavaCompile>("compileJava") {
        dependsOn("compileLimboapiJava")
        classpath += sourceSets["limboapi"].output
    }

    named<JavaCompile>("compileLimboapiJava") {
        options.release.set(21)
        options.encoding = "UTF-8"
    }

    shadowJar {
        archiveBaseName.set("LimboPack")
        archiveClassifier.set("")
        archiveVersion.set(project.version.toString())

        minimize {
            exclude(dependency("org.xerial:sqlite-jdbc"))
            exclude(dependency("com.mysql:mysql-connector-j"))
            exclude(dependency("org.postgresql:postgresql"))
        }

        relocate("at.favre.lib", "com.xhiveee.limboPack.lib.bcrypt")
        relocate("com.zaxxer.hikari", "com.xhiveee.limboPack.lib.hikari")
        relocate("org.yaml.snakeyaml", "com.xhiveee.limboPack.lib.snakeyaml")
    }

    runVelocity {
        velocityVersion(libs.versions.velocity.api.get())
    }

    withType<JavaCompile> {
        options.release.set(21)
        options.encoding = "UTF-8"
    }
}

val templateSource = file("src/main/templates")
val templateDest = layout.buildDirectory.dir("generated/sources/templates")
val generateTemplates = tasks.register<Copy>("generateTemplates") {
    val props = mapOf("version" to project.version)
    inputs.properties(props)

    from(templateSource)
    into(templateDest)
    expand(props)
}

sourceSets.main.configure { java.srcDir(generateTemplates.map { it.outputs }) }

project.eclipse.synchronizationTasks(generateTemplates)
