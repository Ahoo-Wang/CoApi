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

package me.ahoo.coapi.compatibility.explicit

import me.ahoo.coapi.api.CoApi
import me.ahoo.coapi.spring.EnableCoApi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.service.annotation.GetExchange
import reactor.core.publisher.Mono

@Configuration
@EnableCoApi(clients = [ExplicitReactivePingClient::class])
class EnableCoApiTestConfig {
    @Bean
    fun webClientBuilder(): WebClient.Builder = WebClient.builder()
}

@CoApi(baseUrl = "\${compatibility.ping.url}")
interface ExplicitReactivePingClient {
    @GetExchange("/ping")
    fun ping(): Mono<String>
}
