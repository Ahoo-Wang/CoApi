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

package me.ahoo.coapi.spring

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import me.ahoo.coapi.example.consumer.client.GitHubApiClient
import me.ahoo.coapi.spring.client.reactive.WebClientFactoryBean
import me.ahoo.test.asserts.assert
import me.ahoo.test.asserts.assertThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.support.BeanDefinitionRegistry
import org.springframework.beans.factory.support.DefaultListableBeanFactory

class CoApiRegistrarTest {

    private fun mockRegistry(): BeanDefinitionRegistry {
        val registered = mutableSetOf<String>()
        val registry = mockk<BeanDefinitionRegistry>()
        every { registry.containsBeanDefinition(any<String>()) } answers { firstArg<String>() in registered }
        every { registry.registerBeanDefinition(any(), any()) } answers { registered += firstArg<String>() }
        return registry
    }

    @Test
    fun registerDuplicateNameShouldThrow() {
        val registry = mockRegistry()
        val registrar = CoApiRegistrar(registry, ClientMode.REACTIVE)
        val definition1 = CoApiDefinition("SameName", Any::class.java, "http://a", false)
        val definition2 = CoApiDefinition("SameName", String::class.java, "http://b", false)

        assertThrownBy<IllegalStateException> {
            registrar.register(setOf(definition1, definition2))
        }
    }

    @Test
    fun registerDistinctNamesShouldRegisterAll() {
        val registry = mockRegistry()
        val registrar = CoApiRegistrar(registry, ClientMode.REACTIVE)
        val definition1 = CoApiDefinition("ApiA", Any::class.java, "http://a", false)
        val definition2 = CoApiDefinition("ApiB", String::class.java, "http://b", false)

        registrar.register(setOf(definition1, definition2))

        // 2 beans per definition + the shared HttpExchangeAdapterFactory
        verify(exactly = 5) { registry.registerBeanDefinition(any(), any()) }
        verify(exactly = 1) { registry.registerBeanDefinition(HttpExchangeAdapterFactory.BEAN_NAME, any()) }
    }

    @Test
    fun registerShouldKeepExistingHttpExchangeAdapterFactory() {
        val registry = mockRegistry()
        every { registry.containsBeanDefinition(HttpExchangeAdapterFactory.BEAN_NAME) } returns true
        val registrar = CoApiRegistrar(registry, ClientMode.SYNC)

        registrar.register(setOf(CoApiDefinition("ApiA", Any::class.java, "http://a", false)))

        verify(exactly = 0) { registry.registerBeanDefinition(HttpExchangeAdapterFactory.BEAN_NAME, any()) }
        verify(exactly = 2) { registry.registerBeanDefinition(any(), any()) }
    }

    @Test
    fun registerSingleDefinitionShouldAlsoRegisterHttpExchangeAdapterFactory() {
        val registry = mockRegistry()
        val registrar = CoApiRegistrar(registry, ClientMode.REACTIVE)

        registrar.register(CoApiDefinition("ApiA", Any::class.java, "http://a", false))

        verify(exactly = 1) { registry.registerBeanDefinition(HttpExchangeAdapterFactory.BEAN_NAME, any()) }
    }

    @Test
    fun registerWithAutoModeShouldUseClasspathInferredClient() {
        val registry = mockRegistry()
        val registrar = CoApiRegistrar(registry, ClientMode.AUTO)

        registrar.register(CoApiDefinition("ApiA", Any::class.java, "http://a", false))

        // WebFlux is on the test classpath, so AUTO resolves to REACTIVE
        verify(exactly = 1) {
            registry.registerBeanDefinition(
                "ApiA.HttpClient",
                match { it.beanClassName == WebClientFactoryBean::class.java.name }
            )
        }
    }

    @Test
    fun `should expose the client type without instantiating the factory bean`() {
        val beanFactory = DefaultListableBeanFactory()

        CoApiRegistrar(beanFactory, ClientMode.REACTIVE)
            .register(CoApiDefinition("ApiA", GitHubApiClient::class.java, "http://a", false))

        // allowEagerInit = false: how @ConditionalOnMissingBean and @MockitoBean look beans up
        beanFactory.getBeanNamesForType(GitHubApiClient::class.java, true, false).assert()
            .containsExactly("ApiA.CoApi")
    }
}
