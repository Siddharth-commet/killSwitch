plugins {
    application
    java
}

group = "com.killswitch"
version = "1.0.0"

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.xerial:sqlite-jdbc:3.49.1.0")
    implementation("org.slf4j:slf4j-api:2.0.17")
    runtimeOnly("org.slf4j:slf4j-simple:2.0.17")

    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testImplementation("org.assertj:assertj-core:3.25.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.10.2")
}

application {
    mainClass.set("com.killswitch.App")
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    manifest {
        attributes["Main-Class"] = "com.killswitch.App"
    }
}

val copyRuntimeLibs = tasks.register<Copy>("copyRuntimeLibs") {
    from(configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("jpackage-input"))
}

val stageAppJars = tasks.register<Copy>("stageAppJars") {
    dependsOn(tasks.jar, copyRuntimeLibs)
    from(tasks.jar.flatMap { it.archiveFile })
    into(layout.buildDirectory.dir("jpackage-input"))
}

tasks.register<Exec>("packageAppImage") {
    group = "distribution"
    description = "Packages KillSwitch into a self-contained desktop app-image using jpackage."
    dependsOn(stageAppJars)

    val jpackageExe = file("${System.getProperty("java.home")}/bin/jpackage.exe")
        .takeIf { it.exists() }?.absolutePath ?: "jpackage"
    val inputDir = layout.buildDirectory.dir("jpackage-input").get().asFile.absolutePath
    val outputDir = layout.buildDirectory.dir("dist").get().asFile.absolutePath
    val mainJar = tasks.jar.get().archiveFileName.get()

    doFirst {
        delete(file("$outputDir/KillSwitch"))
        mkdir(outputDir)
    }

    commandLine(
        jpackageExe,
        "--type", "app-image",
        "--name", "KillSwitch",
        "--app-version", project.version.toString(),
        "--input", inputDir,
        "--main-jar", mainJar,
        "--main-class", "com.killswitch.App",
        "--dest", outputDir,
        "--vendor", "KillSwitch"
    )
}
