plugins {
    java
}

group = "com.odyssey"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    // Se não resolver, veja a versão exata em https://repo.papermc.io (io/papermc/paper/paper-api)
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.processResources {
    filteringCharset = "UTF-8"
}

tasks.compileJava {
    options.encoding = "UTF-8"
}
