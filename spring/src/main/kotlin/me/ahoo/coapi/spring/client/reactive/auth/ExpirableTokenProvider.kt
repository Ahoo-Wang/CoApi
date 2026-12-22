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

package me.ahoo.coapi.spring.client.reactive.auth

import com.auth0.jwt.JWT
import reactor.core.publisher.Mono
import java.time.Duration

data class ExpirableToken(val token: String, val expireAt: Long) {
    val isExpired: Boolean
        get() = expiresWithin(Duration.ZERO)

    /**
     * Whether the token is expired, or expires within [margin] from now.
     */
    fun expiresWithin(margin: Duration): Boolean {
        return System.currentTimeMillis() + margin.toMillis() > expireAt
    }

    companion object {
        fun String.jwtToExpirableToken(): ExpirableToken {
            val decodedJWT = JwtParserHolder.jwtParser.decodeJwt(this)
            val expiresAt = checkNotNull(decodedJWT.expiresAt) {
                "JWT token has no exp claim - required for expirable tokens."
            }
            return ExpirableToken(this, expiresAt.time)
        }
    }
}

/**
 * Keeps java-jwt optional: only [ExpirableToken.Companion.jwtToExpirableToken] loads it, not [ExpirableToken] itself.
 */
private object JwtParserHolder {
    val jwtParser = JWT()
}

interface ExpirableTokenProvider : HeaderValueProvider {
    fun getToken(): Mono<ExpirableToken>

    override fun getHeaderValue(): Mono<String> {
        return getToken().map { it.token }
    }
}
