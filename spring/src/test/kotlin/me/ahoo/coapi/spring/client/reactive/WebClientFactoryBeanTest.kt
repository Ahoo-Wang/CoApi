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

package me.ahoo.coapi.spring.client.reactive

import io.mockk.every
import io.mockk.mockk
import me.ahoo.coapi.spring.CoApiDefinition
import me.ahoo.coapi.spring.client.ComponentDefinition
import me.ahoo.test.asserts.assert
import me.ahoo.test.asserts.assertThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.BeanFactory
import org.springframework.boot.test.context.FilteredClassLoader
import org.springframework.cloud.client.loadbalancer.reactive.DeferringLoadBalancerExchangeFilterFunction
import org.springframework.cloud.client.loadbalancer.reactive.LoadBalancedExchangeFilterFunction
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction
import org.springframework.cloud.client.loadbalancer.reactive.RetryableLoadBalancerExchangeFilterFunction
import org.springframework.context.support.GenericApplicationContext
import org.springframework.web.reactive.function.client.ExchangeFilterFunction
import org.springframework.web.reactive.function.client.WebClient

class WebClientFactoryBeanTest {

    private val definition = CoApiDefinition(
        name = "testClient",
        apiType = Any::class.java,
        baseUrl = "http://localhost:8080",
        loadBalanced = true
    )

    private fun WebClient.Builder.filters(): List<ExchangeFilterFunction> {
        var filters: List<ExchangeFilterFunction> = emptyList()
        filters { filters = it.toList() }
        return filters
    }

    @Test
    fun `should not add duplicate load balancer filter when deferring filter already present`() {
        val existingFilter = mockk<DeferringLoadBalancerExchangeFilterFunction<ExchangeFilterFunction>>()
        val builder = WebClient.builder().filter(existingFilter)

        LoadBalancedWebClientBuilderCustomizer(mockk()).customize(definition, builder)

        builder.filters().assert().containsExactly(existingFilter)
    }

    @Test
    fun `should add single load balancer filter when none present`() {
        val loadBalancedFilter = mockk<LoadBalancedExchangeFilterFunction>()
        val beanFactory = mockk<BeanFactory>()
        every { beanFactory.getBean(LoadBalancedExchangeFilterFunction::class.java) } returns loadBalancedFilter
        val builder = WebClient.builder()

        LoadBalancedWebClientBuilderCustomizer(beanFactory).customize(definition, builder)

        builder.filters().assert().containsExactly(loadBalancedFilter)
    }

    @Test
    fun `should not leak filters between clients sharing a singleton builder`() {
        val authFilter = ExchangeFilterFunction { request, next -> next.exchange(request) }
        val sharedBuilder = WebClient.builder()
        val filtersByClient = mutableMapOf<String, List<ExchangeFilterFunction>>()
        val clientProperties = ReactiveClientProperties { name ->
            ComponentDefinition(names = if (name == "authClient") listOf("authFilter") else emptyList())
        }
        val recorder = WebClientBuilderCustomizer { definition, builder ->
            filtersByClient[definition.name] = builder.filters()
        }
        GenericApplicationContext().use { context ->
            context.beanFactory.registerSingleton("sharedBuilder", sharedBuilder)
            context.beanFactory.registerSingleton("authFilter", authFilter)
            context.beanFactory.registerSingleton("clientProperties", clientProperties)
            context.beanFactory.registerSingleton("recorder", recorder)
            context.refresh()

            listOf("authClient", "otherClient").forEach { name ->
                val factoryBean = WebClientFactoryBean(definition.copy(name = name, loadBalanced = false))
                factoryBean.setApplicationContext(context)
                factoryBean.getObject()
            }
        }

        filtersByClient["authClient"].assert().containsExactly(authFilter)
        filtersByClient["otherClient"].assert().isEmpty()
        sharedBuilder.filters().assert().isEmpty()
    }

    @Test
    fun `should strip load balancer filters when loadBalanced is false on a load-balanced builder`() {
        val deferringFilter = mockk<DeferringLoadBalancerExchangeFilterFunction<ExchangeFilterFunction>>()
        val reactorFilter = mockk<ReactorLoadBalancerExchangeFilterFunction>()
        val retryableFilter = mockk<RetryableLoadBalancerExchangeFilterFunction>()
        val keepFilter = ExchangeFilterFunction { request, next -> next.exchange(request) }
        val sharedBuilder = WebClient.builder()
            .filter(deferringFilter)
            .filter(keepFilter)
            .filter(reactorFilter)
            .filter(retryableFilter)
        var recordedFilters: List<ExchangeFilterFunction> = emptyList()
        val recorder = WebClientBuilderCustomizer { _, builder ->
            recordedFilters = builder.filters()
        }
        GenericApplicationContext().use { context ->
            context.beanFactory.registerSingleton("sharedBuilder", sharedBuilder)
            context.beanFactory.registerSingleton("recorder", recorder)
            context.refresh()

            val factoryBean = WebClientFactoryBean(definition.copy(loadBalanced = false))
            factoryBean.setApplicationContext(context)
            factoryBean.getObject()
        }

        recordedFilters.assert().containsExactly(keepFilter)
        sharedBuilder.filters().assert().containsExactly(deferringFilter, keepFilter, reactorFilter, retryableFilter)
    }

    @Test
    fun `should preserve explicitly configured filter while stripping inherited load balancer filter`() {
        val inheritedLbFilter = mockk<DeferringLoadBalancerExchangeFilterFunction<ExchangeFilterFunction>>()
        val configuredLbFilter = LoadBalancedExchangeFilterFunction { request, next -> next.exchange(request) }
        val sharedBuilder = WebClient.builder().filter(inheritedLbFilter)
        var recordedFilters: List<ExchangeFilterFunction> = emptyList()
        val clientProperties = ReactiveClientProperties {
            ComponentDefinition(names = listOf("configuredLbFilter"))
        }
        val recorder = WebClientBuilderCustomizer { _, builder ->
            recordedFilters = builder.filters()
        }
        GenericApplicationContext().use { context ->
            context.beanFactory.registerSingleton("sharedBuilder", sharedBuilder)
            context.beanFactory.registerSingleton("configuredLbFilter", configuredLbFilter)
            context.beanFactory.registerSingleton("clientProperties", clientProperties)
            context.beanFactory.registerSingleton("recorder", recorder)
            context.refresh()

            val factoryBean = WebClientFactoryBean(definition.copy(loadBalanced = false))
            factoryBean.setApplicationContext(context)
            factoryBean.getObject()
        }

        recordedFilters.assert().containsExactly(configuredLbFilter)
        sharedBuilder.filters().assert().containsExactly(inheritedLbFilter)
    }

    @Test
    fun `should build non-load-balanced client without Spring Cloud LoadBalancer on the classpath`() {
        GenericApplicationContext().use { context ->
            context.classLoader = FilteredClassLoader(LoadBalancedExchangeFilterFunction::class.java)
            context.beanFactory.registerSingleton("webClientBuilder", WebClient.builder())
            context.refresh()

            val factoryBean = WebClientFactoryBean(definition.copy(loadBalanced = false))
            factoryBean.setApplicationContext(context)
            factoryBean.getObject().assert().isNotNull()
        }
    }

    @Test
    fun `should fail fast when loadBalanced is true without Spring Cloud LoadBalancer on the classpath`() {
        GenericApplicationContext().use { context ->
            context.classLoader = FilteredClassLoader(LoadBalancedExchangeFilterFunction::class.java)
            context.beanFactory.registerSingleton("webClientBuilder", WebClient.builder())
            context.refresh()

            val factoryBean = WebClientFactoryBean(definition.copy(loadBalanced = true))
            factoryBean.setApplicationContext(context)
            assertThrownBy<IllegalStateException> {
                factoryBean.getObject()
            }.hasMessageContaining("Spring Cloud LoadBalancer is not on the classpath")
        }
    }
}
