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

import io.gitlab.arturbosch.detekt.extensions.DetektExtension

java {
    registerFeature("reactiveSupport") {
        usingSourceSet(sourceSets[SourceSet.MAIN_SOURCE_SET_NAME])
        capability(group.toString(), "reactive-support", version.toString())
    }
    registerFeature("syncSupport") {
        usingSourceSet(sourceSets[SourceSet.MAIN_SOURCE_SET_NAME])
        capability(group.toString(), "sync-support", version.toString())
    }
}

plugins {
    alias(libs.plugins.kotlin.spring)
    kotlin("kapt")
}
dependencies {
    kapt(platform(project(":dependencies")))
    api(project(":spring"))
    "reactiveSupportImplementation"("org.springframework.boot:spring-boot-webclient") {
        version { prefer(libs.versions.spring.boot.get()) }
    }
    "syncSupportImplementation"("org.springframework.boot:spring-boot-restclient") {
        version { prefer(libs.versions.spring.boot.get()) }
    }
    api("org.springframework.boot:spring-boot-starter") {
        version { prefer(libs.versions.spring.boot.get()) }
    }
    // Boot binds the constructor-based CoApiProperties through Kotlin reflection. Plain Java applications don't have it.
    runtimeOnly("org.jetbrains.kotlin:kotlin-reflect")
    kapt("org.springframework.boot:spring-boot-configuration-processor")
    kapt("org.springframework.boot:spring-boot-autoconfigure-processor")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webflux")
    testImplementation("org.springframework.cloud:spring-cloud-commons")
    testImplementation(project(":example-provider-api"))
    testImplementation(project(":example-consumer-client"))
}

configure<DetektExtension> {
    source.from("src/consumerTest/kotlin")
}

testing {
    suites {
        // What an application really gets: the starter's published runtime dependencies plus a client starter.
        // Keep the optional dependencies out, see MinimalClasspathTest.
        register<JvmTestSuite>("consumerTest") {
            useJUnitJupiter(libs.versions.junit)
            dependencies {
                implementation(project())
                implementation(platform(libs.spring.boot.dependencies))
                implementation(platform(libs.fluent.assert.bom))
                implementation("org.springframework.boot:spring-boot-starter-restclient")
                implementation("org.springframework.boot:spring-boot-test")
                implementation("me.ahoo.test:fluent-assert-core")
            }
        }
    }
}

tasks.check {
    dependsOn("consumerTest")
}
