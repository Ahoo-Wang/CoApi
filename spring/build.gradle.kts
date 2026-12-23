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

java {
    registerFeature("reactiveSupport") {
        usingSourceSet(sourceSets[SourceSet.MAIN_SOURCE_SET_NAME])
        capability(group.toString(), "reactive-support", version.toString())
    }
    registerFeature("lbSupport") {
        usingSourceSet(sourceSets[SourceSet.MAIN_SOURCE_SET_NAME])
        capability(group.toString(), "lb-support", version.toString())
    }
    registerFeature("jwtSupport") {
        usingSourceSet(sourceSets[SourceSet.MAIN_SOURCE_SET_NAME])
        capability(group.toString(), "jwt-support", version.toString())
    }
}

// Fallback versions for consumers without a Spring/Boot/Cloud BOM. Using prefer() ensures
// Gradle metadata always yields to the consumer's BOM (including earlier Boot 4.0.x lines)
// while CoApi's own build still resolves exact versions from internalPlatform.
val springFrameworkPreferredVersion = "7.0.12"
val slf4jPreferredVersion = "2.0.20"
val springBootPreferredVersion = libs.versions.spring.boot.get()
val springCloudCommonsPreferredVersion = "5.0.6"

dependencies {
    api(project(":api"))
    api("org.springframework:spring-context") {
        version { prefer(springFrameworkPreferredVersion) }
    }
    api("org.springframework:spring-web") {
        version { prefer(springFrameworkPreferredVersion) }
    }
    implementation("org.slf4j:slf4j-api") {
        version { prefer(slf4jPreferredVersion) }
    }
    implementation(libs.kotlin.logging)
    "reactiveSupportImplementation"("org.springframework.boot:spring-boot-webclient") {
        version { prefer(springBootPreferredVersion) }
    }
    "lbSupportImplementation"("org.springframework.cloud:spring-cloud-commons") {
        version { prefer(springCloudCommonsPreferredVersion) }
    }
    "jwtSupportImplementation"(libs.java.jwt)
    testImplementation("io.projectreactor:reactor-test")
    testImplementation("io.projectreactor.kotlin:reactor-kotlin-extensions")
    testImplementation(project(":example-provider-api"))
    testImplementation(project(":example-consumer-client"))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}