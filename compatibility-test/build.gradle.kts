/*
 * Copyright [2022-present] [ahoo wang <ahoowang@qq.com> (https://github.com/Ahoo-Wang)].
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *      http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.spring") version "2.4.21"
}

val springBootVersion = providers.gradleProperty("springBootVersion").orElse("4.1.4").get()
val coapiVersion = providers.gradleProperty("coapiVersion").getOrElse(
    file("../gradle.properties").readLines()
        .first { it.startsWith("version=") }
        .substringAfter("version=")
        .trim()
)
val compatibilityRepo = providers.gradleProperty("compatibilityRepo")
    .map { file(it) }
    .orElse(file("../build/compatibility-repo"))
    .get()

repositories {
    maven {
        name = "compatibility"
        url = compatibilityRepo.toURI()
        content {
            includeGroup("me.ahoo.coapi")
        }
    }
    mavenCentral()
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    implementation(platform("me.ahoo.coapi:coapi-bom:$coapiVersion"))

    implementation("me.ahoo.coapi:coapi-spring-boot-starter")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation("org.springframework.boot:spring-boot-starter-webclient")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
    systemProperty("expectedSpringBootVersion", springBootVersion)
    systemProperty("coapiVersion", coapiVersion)
    systemProperty("compatibilityRepo", compatibilityRepo.absolutePath)
    testLogging {
        exceptionFormat = TestExceptionFormat.FULL
        showStandardStreams = true
    }
}
