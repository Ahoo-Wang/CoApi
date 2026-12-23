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

package me.ahoo.coapi.compatibility

import com.sun.net.httpserver.HttpServer
import me.ahoo.coapi.compatibility.explicit.EnableCoApiTestConfig
import me.ahoo.coapi.compatibility.explicit.ExplicitReactivePingClient
import me.ahoo.coapi.compatibility.reactive.ReactivePingClient
import me.ahoo.coapi.compatibility.reactive.ReactiveTestApp
import me.ahoo.coapi.compatibility.sync.SyncPingClient
import me.ahoo.coapi.compatibility.sync.SyncTestApp
import me.ahoo.coapi.spring.ClientMode
import me.ahoo.coapi.spring.boot.starter.CoApiProperties
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.springframework.boot.SpringBootVersion
import org.springframework.boot.WebApplicationType
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.core.SpringVersion
import org.springframework.util.ClassUtils
import java.io.File
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

class PublishedArtifactCompatibilityTest {

    companion object {
        private lateinit var server: HttpServer
        private lateinit var baseUrl: String

        @BeforeAll
        @JvmStatic
        fun startServer() {
            server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/ping") { exchange ->
                val body = "pong".toByteArray(StandardCharsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            server.start()
            baseUrl = "http://127.0.0.1:${server.address.port}"
        }

        @AfterAll
        @JvmStatic
        fun stopServer() {
            server.stop(0)
        }
    }

    @Test
    fun publishedMetadataShouldNotLeakInternalPlatformOrTestTools() {
        val repoDir = File(requireNotNull(System.getProperty("compatibilityRepo")))
        val coapiVersion = requireNotNull(System.getProperty("coapiVersion"))
        val forbiddenTokens = listOf(
            "coapi-dependencies",
            "spring-boot-dependencies",
            "spring-cloud-dependencies",
            "fluent-assert",
            "mockk",
            "detekt-formatting",
        )
        val libraryArtifacts = listOf("coapi-api", "coapi-spring", "coapi-spring-boot-starter")
        for (artifact in libraryArtifacts) {
            val artifactDir = File(repoDir, "me/ahoo/coapi/$artifact/$coapiVersion")
            for (ext in listOf("pom", "module")) {
                val metadataFile = File(artifactDir, "$artifact-$coapiVersion.$ext")
                assertTrue(metadataFile.isFile, "Expected published metadata file to exist: ${metadataFile.path}")
                val content = metadataFile.readText(StandardCharsets.UTF_8)
                for (token in forbiddenTokens) {
                    assertFalse(
                        content.contains(token),
                        "${metadataFile.name} must not reference '$token'"
                    )
                }
            }
        }

        // Verify Spring / Boot / Cloud / SLF4J dependencies use "prefers" (not "requires")
        // in Gradle module metadata so consumers on earlier Boot 4.x lines are never forced upward.
        val preferredDependenciesByArtifact = mapOf(
            "coapi-spring" to listOf(
                "org.springframework" to "spring-context",
                "org.springframework" to "spring-web",
                "org.slf4j" to "slf4j-api",
                "org.springframework.boot" to "spring-boot-webclient",
                "org.springframework.cloud" to "spring-cloud-commons",
            ),
            "coapi-spring-boot-starter" to listOf(
                "org.springframework.boot" to "spring-boot-starter",
                "org.springframework.boot" to "spring-boot-webclient",
                "org.springframework.boot" to "spring-boot-restclient",
            ),
        )
        for ((artifact, deps) in preferredDependenciesByArtifact) {
            val moduleFile = File(repoDir, "me/ahoo/coapi/$artifact/$coapiVersion/$artifact-$coapiVersion.module")
            val content = moduleFile.readText(StandardCharsets.UTF_8)
            for ((group, module) in deps) {
                val blockRegex = Regex(
                    """\{\s*"group"\s*:\s*"${Regex.escape(group)}"\s*,\s*"module"\s*:\s*"${Regex.escape(module)}"\s*,\s*"version"\s*:\s*\{([^}]*)\}"""
                )
                val matches = blockRegex.findAll(content).toList()
                assertTrue(
                    matches.isNotEmpty(),
                    "Expected dependency $group:$module with version block in ${moduleFile.name}"
                )
                for (match in matches) {
                    val versionBlock = match.groupValues[1]
                    assertTrue(
                        versionBlock.contains("\"prefers\""),
                        "$group:$module in ${moduleFile.name} must use 'prefers', got: {$versionBlock}"
                    )
                    assertFalse(
                        versionBlock.contains("\"requires\""),
                        "$group:$module in ${moduleFile.name} must not use 'requires', got: {$versionBlock}"
                    )
                }
            }
        }
    }

    @Test
    fun shouldNotOverrideTargetSpringBootVersionOrLeakInternalTools() {
        val expectedVersion = requireNotNull(System.getProperty("expectedSpringBootVersion")) {
            "System property 'expectedSpringBootVersion' must be set"
        }
        assertEquals(
            expectedVersion,
            SpringBootVersion.getVersion(),
            "CoApi must not override the consumer's Spring Boot version"
        )
        assertEquals(
            expectedVersion,
            AutoConfiguration::class.java.`package`.implementationVersion,
            "CoApi must not override the consumer's spring-boot-autoconfigure version"
        )
        val expectedSpringMajorMinor = if (expectedVersion.startsWith("4.2.")) "7.1." else "7.0."
        val actualSpringVersion = requireNotNull(SpringVersion.getVersion())
        assertTrue(
            actualSpringVersion.startsWith(expectedSpringMajorMinor),
            "Expected Spring Framework $expectedSpringMajorMinor* for Boot $expectedVersion, got $actualSpringVersion"
        )
        assertFalse(
            ClassUtils.isPresent("io.mockk.MockK", javaClass.classLoader),
            "Internal test dependency mockk must not leak to consumers"
        )
        assertFalse(
            ClassUtils.isPresent("me.ahoo.test.asserts.Asserts", javaClass.classLoader),
            "Internal test dependency fluent-assert must not leak to consumers"
        )
        assertFalse(
            ClassUtils.isPresent("io.gitlab.arturbosch.detekt.formatting.FormattingProvider", javaClass.classLoader),
            "Internal lint dependency detekt-formatting must not leak to consumers"
        )
    }

    @Test
    fun syncAutoConfigurationAndHttpExecutionShouldWork() {
        SpringApplicationBuilder(SyncTestApp::class.java)
            .web(WebApplicationType.NONE)
            .properties(
                "coapi.mode=SYNC",
                "coapi.clients.SyncPingClient.base-url=$baseUrl",
            )
            .run()
            .use { context ->
                val properties = context.getBean(CoApiProperties::class.java)
                assertEquals(ClientMode.SYNC, properties.mode)
                val client = context.getBean(SyncPingClient::class.java)
                assertEquals("pong", client.ping())
            }
    }

    @Test
    fun reactiveAutoConfigurationAndHttpExecutionShouldWork() {
        SpringApplicationBuilder(ReactiveTestApp::class.java)
            .web(WebApplicationType.NONE)
            .properties(
                "coapi.mode=REACTIVE",
                "coapi.clients.ReactivePingClient.base-url=$baseUrl",
            )
            .run()
            .use { context ->
                val properties = context.getBean(CoApiProperties::class.java)
                assertEquals(ClientMode.REACTIVE, properties.mode)
                val client = context.getBean(ReactivePingClient::class.java)
                assertEquals("pong", client.ping().block())
            }
    }

    @Test
    fun enableCoApiRegistrationAndHttpExecutionShouldWork() {
        System.setProperty("compatibility.ping.url", baseUrl)
        try {
            AnnotationConfigApplicationContext(EnableCoApiTestConfig::class.java).use { context ->
                val client = context.getBean(ExplicitReactivePingClient::class.java)
                assertEquals("pong", client.ping().block())
            }
        } finally {
            System.clearProperty("compatibility.ping.url")
        }
    }
}
