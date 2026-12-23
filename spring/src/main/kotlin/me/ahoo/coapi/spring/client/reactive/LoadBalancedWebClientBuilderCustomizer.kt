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

import me.ahoo.coapi.spring.CoApiDefinition
import org.springframework.beans.factory.BeanFactory
import org.springframework.cloud.client.loadbalancer.reactive.DeferringLoadBalancerExchangeFilterFunction
import org.springframework.cloud.client.loadbalancer.reactive.LoadBalancedExchangeFilterFunction
import org.springframework.web.reactive.function.client.ExchangeFilterFunction
import org.springframework.web.reactive.function.client.WebClient

/**
 * Aligns Spring Cloud's load-balancing filters on a [WebClient.Builder] with [CoApiDefinition.loadBalanced]:
 * adds [LoadBalancedExchangeFilterFunction] when load balanced (unless the builder already carries one),
 * or strips any pre-existing load-balancing filters (e.g. inherited from a `@LoadBalanced` primary builder)
 * when not load balanced.
 *
 * Only loaded when Spring Cloud LoadBalancer is on the classpath, so Spring Cloud stays an optional dependency.
 */
internal class LoadBalancedWebClientBuilderCustomizer(
    private val beanFactory: BeanFactory
) : WebClientBuilderCustomizer {
    companion object {
        const val FILTER_CLASS_NAME =
            "org.springframework.cloud.client.loadbalancer.reactive.LoadBalancedExchangeFilterFunction"

        private fun isLoadBalancerFilter(filter: ExchangeFilterFunction): Boolean {
            return filter is LoadBalancedExchangeFilterFunction ||
                filter is DeferringLoadBalancerExchangeFilterFunction<*>
        }
    }

    override fun customize(coApiDefinition: CoApiDefinition, builder: WebClient.Builder) {
        builder.filters { filters ->
            if (coApiDefinition.loadBalanced) {
                if (filters.none(::isLoadBalancerFilter)) {
                    filters.add(beanFactory.getBean(LoadBalancedExchangeFilterFunction::class.java))
                }
            } else {
                filters.removeIf(::isLoadBalancerFilter)
            }
        }
    }
}
