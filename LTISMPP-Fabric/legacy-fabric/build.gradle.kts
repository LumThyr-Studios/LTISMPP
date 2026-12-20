plugins {
    // Fabric Loom：处理 Minecraft 映射、重映射与模组打包
    id("fabric-loom") version "1.10.5"
}

version = "1.0.0"
group = "com.ltigamestudios"

base {
    archivesName.set("LTISMPP")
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
