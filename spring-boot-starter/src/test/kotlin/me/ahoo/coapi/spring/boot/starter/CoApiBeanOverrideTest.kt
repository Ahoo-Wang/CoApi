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

package me.ahoo.coapi.spring.boot.starter

import me.ahoo.coapi.example.consumer.client.GitHubApiClient
import me.ahoo.coapi.example.provider.client.TodoClient
import me.ahoo.coapi.spring.EnableCoApi
import me.ahoo.test.asserts.assert
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webclient.autoconfigure.WebClientAutoConfiguration
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean

/**
 * Applications replace CoApi clients in their tests with Spring's bean overrides, which look beans up by type
 * without initializing factory beans.
 */
@SpringBootTest(
    classes = [BeanOverrideConfiguration::class],
    properties = ["github.url=http://localhost", "coapi.clients.TodoClient.load-balanced=false"]
)
class CoApiBeanOverrideTest {
    @MockitoBean
    private lateinit var gitHubApiClient: GitHubApiClient

    @MockitoSpyBean
    private lateinit var todoClient: TodoClient

    @Autowired
    private lateinit var consumer: ClientConsumer

    @Test
    fun `MockitoBean should replace the client`() {
        consumer.gitHubApiClient.assert().isSameAs(gitHubApiClient)
        Mockito.mockingDetails(consumer.gitHubApiClient).isMock.assert().isTrue()
    }

    @Test
    fun `MockitoSpyBean should wrap the client`() {
        consumer.todoClient.assert().isSameAs(todoClient)
        // Spring spies on a JDK proxy with a mock that delegates to it, so this is not an `isSpy` mock
        Mockito.mockingDetails(consumer.todoClient).isMock.assert().isTrue()
    }
}

class ClientConsumer(val gitHubApiClient: GitHubApiClient, val todoClient: TodoClient)

@Configuration(proxyBeanMethods = false)
@Import(ClientConsumer::class)
@EnableCoApi(clients = [GitHubApiClient::class, TodoClient::class])
@ImportAutoConfiguration(WebClientAutoConfiguration::class, CoApiAutoConfiguration::class)
class BeanOverrideConfiguration
