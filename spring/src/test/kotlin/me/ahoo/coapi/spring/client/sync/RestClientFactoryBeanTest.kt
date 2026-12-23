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

package me.ahoo.coapi.spring.client.sync

import io.mockk.every
import io.mockk.mockk
import me.ahoo.coapi.spring.CoApiDefinition
import me.ahoo.coapi.spring.client.ComponentDefinition
import me.ahoo.test.asserts.assert
import me.ahoo.test.asserts.assertThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.BeanFactory
import org.springframework.boot.test.context.FilteredClassLoader
import org.springframework.cloud.client.loadbalancer.BlockingLoadBalancerInterceptor
import org.springframework.cloud.client.loadbalancer.DeferringLoadBalancerInterceptor
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor
import org.springframework.context.support.GenericApplicationContext
import org.springframework.http.client.ClientHttpRequestInterceptor
import org.springframework.web.client.RestClient

class RestClientFactoryBeanTest {

    private val definition = CoApiDefinition(
        name = "testClient",
        apiType = Any::class.java,
        baseUrl = "http://localhost:8080",
        loadBalanced = true
    )

    private fun RestClient.Builder.interceptors(): List<ClientHttpRequestInterceptor> {
        var interceptors: List<ClientHttpRequestInterceptor> = emptyList()
        requestInterceptors { interceptors = it.toList() }
        return interceptors
    }

    @Test
    fun `should not add duplicate load balancer interceptor when already present`() {
        val existingInterceptor = mockk<LoadBalancerInterceptor>()
        val builder = RestClient.builder().requestInterceptor(existingInterceptor)

        LoadBalancedRestClientBuilderCustomizer(mockk()).customize(definition, builder)

        builder.interceptors().assert().containsExactly(existingInterceptor)
    }

    @Test
    fun `should not add duplicate load balancer interceptor when deferring interceptor already present`() {
        val existingInterceptor = mockk<DeferringLoadBalancerInterceptor>()
        val builder = RestClient.builder().requestInterceptor(existingInterceptor)

        LoadBalancedRestClientBuilderCustomizer(mockk()).customize(definition, builder)

        builder.interceptors().assert().containsExactly(existingInterceptor)
    }

    @Test
    fun `should add single load balancer interceptor when none present`() {
        val loadBalancerInterceptor = mockk<BlockingLoadBalancerInterceptor>()
        val beanFactory = mockk<BeanFactory>()
        every { beanFactory.getBean(BlockingLoadBalancerInterceptor::class.java) } returns loadBalancerInterceptor
        val builder = RestClient.builder()

        LoadBalancedRestClientBuilderCustomizer(beanFactory).customize(definition, builder)

        builder.interceptors().assert().containsExactly(loadBalancerInterceptor)
    }

    @Test
    fun `should not leak interceptors between clients sharing a singleton builder`() {
        val authInterceptor = ClientHttpRequestInterceptor { request, body, execution ->
            execution.execute(request, body)
        }
        val sharedBuilder = RestClient.builder()
        val interceptorsByClient = mutableMapOf<String, List<ClientHttpRequestInterceptor>>()
        val clientProperties = SyncClientProperties { name ->
            ComponentDefinition(names = if (name == "authClient") listOf("authInterceptor") else emptyList())
        }
        val recorder = RestClientBuilderCustomizer { definition, builder ->
            interceptorsByClient[definition.name] = builder.interceptors()
        }
        GenericApplicationContext().use { context ->
            context.beanFactory.registerSingleton("sharedBuilder", sharedBuilder)
            context.beanFactory.registerSingleton("authInterceptor", authInterceptor)
            context.beanFactory.registerSingleton("clientProperties", clientProperties)
            context.beanFactory.registerSingleton("recorder", recorder)
            context.refresh()

            listOf("authClient", "otherClient").forEach { name ->
                val factoryBean = RestClientFactoryBean(definition.copy(name = name, loadBalanced = false))
                factoryBean.setApplicationContext(context)
                factoryBean.getObject()
            }
        }

        interceptorsByClient["authClient"].assert().containsExactly(authInterceptor)
        interceptorsByClient["otherClient"].assert().isEmpty()
        sharedBuilder.interceptors().assert().isEmpty()
    }

    @Test
    fun `should strip load balancer interceptors when loadBalanced is false on a load-balanced builder`() {
        val deferringInterceptor = mockk<DeferringLoadBalancerInterceptor>()
        val lbInterceptor = mockk<LoadBalancerInterceptor>()
        val blockingLbInterceptor = mockk<BlockingLoadBalancerInterceptor>()
        val keepInterceptor = ClientHttpRequestInterceptor { request, body, execution ->
            execution.execute(request, body)
        }
        val sharedBuilder = RestClient.builder()
            .requestInterceptor(deferringInterceptor)
            .requestInterceptor(keepInterceptor)
            .requestInterceptor(lbInterceptor)
            .requestInterceptor(blockingLbInterceptor)
        var recordedInterceptors: List<ClientHttpRequestInterceptor> = emptyList()
        val recorder = RestClientBuilderCustomizer { _, builder ->
            recordedInterceptors = builder.interceptors()
        }
        GenericApplicationContext().use { context ->
            context.beanFactory.registerSingleton("sharedBuilder", sharedBuilder)
            context.beanFactory.registerSingleton("recorder", recorder)
            context.refresh()

            val factoryBean = RestClientFactoryBean(definition.copy(loadBalanced = false))
            factoryBean.setApplicationContext(context)
            factoryBean.getObject()
        }

        recordedInterceptors.assert().containsExactly(keepInterceptor)
        sharedBuilder.interceptors().assert()
            .containsExactly(deferringInterceptor, keepInterceptor, lbInterceptor, blockingLbInterceptor)
    }

    @Test
    fun `should preserve explicitly configured interceptor while stripping inherited load balancer interceptor`() {
        val inheritedLbInterceptor = mockk<DeferringLoadBalancerInterceptor>()
        val configuredLbInterceptor = BlockingLoadBalancerInterceptor { request, body, execution ->
            execution.execute(request, body)
        }
        val sharedBuilder = RestClient.builder().requestInterceptor(inheritedLbInterceptor)
        var recordedInterceptors: List<ClientHttpRequestInterceptor> = emptyList()
        val clientProperties = SyncClientProperties {
            ComponentDefinition(names = listOf("configuredLbInterceptor"))
        }
        val recorder = RestClientBuilderCustomizer { _, builder ->
            recordedInterceptors = builder.interceptors()
        }
        GenericApplicationContext().use { context ->
            context.beanFactory.registerSingleton("sharedBuilder", sharedBuilder)
            context.beanFactory.registerSingleton("configuredLbInterceptor", configuredLbInterceptor)
            context.beanFactory.registerSingleton("clientProperties", clientProperties)
            context.beanFactory.registerSingleton("recorder", recorder)
            context.refresh()

            val factoryBean = RestClientFactoryBean(definition.copy(loadBalanced = false))
            factoryBean.setApplicationContext(context)
            factoryBean.getObject()
        }

        recordedInterceptors.assert().containsExactly(configuredLbInterceptor)
        sharedBuilder.interceptors().assert().containsExactly(inheritedLbInterceptor)
    }

    @Test
    fun `should build non-load-balanced client without Spring Cloud LoadBalancer on the classpath`() {
        GenericApplicationContext().use { context ->
            context.classLoader = FilteredClassLoader(BlockingLoadBalancerInterceptor::class.java)
            context.beanFactory.registerSingleton("restClientBuilder", RestClient.builder())
            context.refresh()

            val factoryBean = RestClientFactoryBean(definition.copy(loadBalanced = false))
            factoryBean.setApplicationContext(context)
            factoryBean.getObject().assert().isNotNull()
        }
    }

    @Test
    fun `should fail fast when loadBalanced is true without Spring Cloud LoadBalancer on the classpath`() {
        GenericApplicationContext().use { context ->
            context.classLoader = FilteredClassLoader(BlockingLoadBalancerInterceptor::class.java)
            context.beanFactory.registerSingleton("restClientBuilder", RestClient.builder())
            context.refresh()

            val factoryBean = RestClientFactoryBean(definition.copy(loadBalanced = true))
            factoryBean.setApplicationContext(context)
            assertThrownBy<IllegalStateException> {
                factoryBean.getObject()
            }.hasMessageContaining("Spring Cloud LoadBalancer is not on the classpath")
        }
    }
}
