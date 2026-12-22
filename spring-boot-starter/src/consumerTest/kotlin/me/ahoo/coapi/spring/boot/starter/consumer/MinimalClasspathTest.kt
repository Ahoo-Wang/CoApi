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

package me.ahoo.coapi.spring.boot.starter.consumer

import me.ahoo.coapi.api.CoApi
import me.ahoo.coapi.spring.ClientMode
import me.ahoo.coapi.spring.boot.starter.CoApiAutoConfiguration
import me.ahoo.coapi.spring.boot.starter.CoApiProperties
import me.ahoo.coapi.spring.client.reactive.auth.ExpirableToken
import me.ahoo.test.asserts.assert
import org.assertj.core.api.AssertionsForInterfaceTypes
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.getBean
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.http.client.ClientHttpRequestInterceptor
import org.springframework.util.ClassUtils
import org.springframework.web.service.annotation.GetExchange

/**
 * Runs with only what an application gets from the starter plus `spring-boot-starter-restclient`.
 *
 * The regular test classpath contains most optional dependencies, and Kotlin reflection through test libraries,
 * so it cannot detect that CoApi needs something it does not ship.
 */
class MinimalClasspathTest {

    @ParameterizedTest
    @ValueSource(
        strings = [
            "com.auth0.jwt.JWT",
            "org.springframework.web.reactive.function.client.WebClient",
            "org.springframework.cloud.client.loadbalancer.LoadBalanced",
        ]
    )
    fun optionalDependenciesShouldBeAbsent(className: String) {
        ClassUtils.isPresent(className, javaClass.classLoader).assert().isFalse()
    }

    @Test
    fun coApiPropertiesShouldBind() {
        ApplicationContextRunner()
            .withConfiguration(
                AutoConfigurations.of(RestClientAutoConfiguration::class.java, CoApiAutoConfiguration::class.java)
            )
            .withBean("noOpInterceptor", ClientHttpRequestInterceptor::class.java, {
                ClientHttpRequestInterceptor { request, body, execution -> execution.execute(request, body) }
            })
            .withPropertyValues(
                "coapi.mode=SYNC",
                "coapi.base-packages=${javaClass.packageName}",
                "coapi.clients.MinimalClient.base-url=http://overridden",
                "coapi.clients.MinimalClient.load-balanced=false",
                "coapi.clients.MinimalClient.sync.interceptor.names=noOpInterceptor",
            )
            .run { context ->
                AssertionsForInterfaceTypes.assertThat(context)
                    .hasNotFailed()
                    .hasSingleBean(MinimalClient::class.java)
                context.getBean<MinimalClient>()

                val properties = context.getBean<CoApiProperties>()
                properties.mode.assert().isEqualTo(ClientMode.SYNC)
                properties.getBaseUri("MinimalClient").assert().isEqualTo("http://overridden")
                properties.getLoadBalanced("MinimalClient").assert().isFalse()
                properties.getInterceptor("MinimalClient").names.assert().containsExactly("noOpInterceptor")
            }
    }

    @Test
    fun expirableTokenShouldNotNeedJavaJwt() {
        ExpirableToken("opaque-token", System.currentTimeMillis() + 60_000).isExpired.assert().isFalse()
    }
}

@CoApi(baseUrl = "http://annotated")
interface MinimalClient {
    @GetExchange("/")
    fun get(): String
}
