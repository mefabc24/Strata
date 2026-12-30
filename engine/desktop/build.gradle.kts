plugins {
    kotlin("jvm")
    `java-library`
    `maven-publish`
}

group = "com.mefabc24.strata"
version = "0.4.0"

dependencies {
    api(project(":engine:core"))

    api("com.badlogicgames.gdx:gdx-backend-lwjgl3:1.14.2")

    runtimeOnly("com.badlogicgames.gdx:gdx-platform:1.14.2:natives-desktop")
    runtimeOnly("com.badlogicgames.gdx:gdx-freetype-platform:1.14.2:natives-desktop")

    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(21)
}

java {
    withSourcesJar()
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
        }
    }
}

tasks.test {
    useJUnitPlatform()
}

// Developer tool: neither published nor part of the regular test tasks.
val benchmark = sourceSets.create("benchmark") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

configurations[benchmark.implementationConfigurationName]
    .extendsFrom(configurations.api.get(), configurations.implementation.get())
configurations[benchmark.runtimeOnlyConfigurationName]
    .extendsFrom(configurations.runtimeOnly.get())

tasks.check {
    dependsOn(benchmark.classesTaskName)
}

tasks.register<JavaExec>("renderBenchmark") {
    group = "verification"
    description = "Measures world rendering for seeded scenes in a hidden window."
    classpath = benchmark.runtimeClasspath
    mainClass.set("com.mefabc24.strata.benchmark.RenderBenchmarkKt")
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    jvmArgs("-Xms4g", "-Xmx4g", "-XX:+UseG1GC")
}
