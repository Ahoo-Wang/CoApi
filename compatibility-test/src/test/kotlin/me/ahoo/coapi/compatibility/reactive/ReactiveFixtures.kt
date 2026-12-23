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

package me.ahoo.coapi.compatibility.reactive

import me.ahoo.coapi.api.CoApi
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.web.service.annotation.GetExchange
import reactor.core.publisher.Mono

@SpringBootApplication
class ReactiveTestApp

@CoApi(baseUrl = "http://placeholder")
interface ReactivePingClient {
    @GetExchange("/ping")
    fun ping(): Mono<String>
}
