plugins {
    // Fabric Loom：处理 Minecraft 映射、重映射与模组打包
    id("fabric-loom") version "1.10.5"
}

version = "1.1.0"
group = "com.ltigamestudios"

base {
    // 产物：build/libs/LTISMPP-Fabric-1.1.0.jar
    archivesName.set("LTISMPP-Fabric")
}

repositories {
    maven("https://maven.fabricmc.net/") { name = "Fabric" }
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:1.20.1")
    mappings("net.fabricmc:yarn:1.20.1+build.10:v2")
    modImplementation("net.fabricmc:fabric-loader:0.16.10")
    modImplementation("net.fabricmc.fabric-api:fabric-api:0.91.1+1.20.1")

    // 单元测试只覆盖配置、HTTP 客户端和业务协议，不启动 Minecraft 服务端
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

loom {
    // 纯服务端模组：只使用 server jar，避免 client+server 合并
    serverOnlyMinecraftJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
}

// fabric.mod.json 中的 ${version} 用 Gradle 项目版本展开
tasks.named<ProcessResources>("processResources") {
    filteringCharset = "UTF-8"
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") {
        expand("version" to project.version)
    }
}

tasks.named<Jar>("jar") {
    manifest {
        attributes(
            "Implementation-Title" to "LTISMPP-Fabric",
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to "LTI Game Studios",
        )
    }
}

tasks.named<Test>("test") {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
