import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins { kotlin("jvm") version "1.9.24" }
group = "kr.terre.drone"
version = "1.0.5"

repositories {
    mavenCentral()
    maven("https://maven.hqservice.kr/repository/maven-public")
    maven("https://repo.papermc.io/repository/maven-public/")
}
dependencies {
    compileOnly("io.papermc.paper:paper-api:1.20.1-R0.1-SNAPSHOT")
    compileOnly(fileTree("libs") { include("*.jar") })
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
    compileOnly("io.insert-koin:koin-core-jvm:3.6.0-Beta4")
    testImplementation(kotlin("test"))
}
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
tasks.withType<KotlinCompile>().configureEach { kotlinOptions.jvmTarget = "17" }
tasks {
    processResources {
        filteringCharset = "UTF-8"
        filesMatching("plugin.yml") { expand("version" to project.version) }
    }
    test { useJUnitPlatform() }
    jar {
        archiveFileName.set("${rootProject.name}-${project.version}.jar")
        destinationDirectory.set(file("C:\\Users\\User\\Desktop\\마크 서버\\마크 자료\\플러그인\\TR플러그인"))
    }
}
