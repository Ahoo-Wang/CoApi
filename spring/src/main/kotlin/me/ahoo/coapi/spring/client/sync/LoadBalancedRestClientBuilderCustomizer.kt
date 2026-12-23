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

import me.ahoo.coapi.spring.CoApiDefinition
import org.springframework.beans.factory.BeanFactory
import org.springframework.cloud.client.loadbalancer.BlockingLoadBalancerInterceptor
import org.springframework.cloud.client.loadbalancer.DeferringLoadBalancerInterceptor
import org.springframework.http.client.ClientHttpRequestInterceptor
import org.springframework.web.client.RestClient

/**
 * Aligns Spring Cloud's load-balancing interceptors on a [RestClient.Builder] with [CoApiDefinition.loadBalanced]:
 * adds [BlockingLoadBalancerInterceptor] (including its retry variant) when load balanced (unless the builder
 * already carries one), or strips any pre-existing load-balancing interceptors (e.g. inherited from a
 * `@LoadBalanced` primary builder) when not load balanced.
 *
 * Only loaded when Spring Cloud LoadBalancer is on the classpath, so Spring Cloud stays an optional dependency.
 */
internal class LoadBalancedRestClientBuilderCustomizer(
    private val beanFactory: BeanFactory
) : RestClientBuilderCustomizer {
    companion object {
        const val INTERCEPTOR_CLASS_NAME = "org.springframework.cloud.client.loadbalancer.BlockingLoadBalancerInterceptor"

        private fun isLoadBalancerInterceptor(interceptor: ClientHttpRequestInterceptor): Boolean {
            return interceptor is BlockingLoadBalancerInterceptor || interceptor is DeferringLoadBalancerInterceptor
        }
    }

    override fun customize(coApiDefinition: CoApiDefinition, builder: RestClient.Builder) {
        builder.requestInterceptors { interceptors ->
            if (coApiDefinition.loadBalanced) {
                if (interceptors.none(::isLoadBalancerInterceptor)) {
                    interceptors.add(beanFactory.getBean(BlockingLoadBalancerInterceptor::class.java))
                }
            } else {
                interceptors.removeIf(::isLoadBalancerInterceptor)
            }
        }
    }
}
