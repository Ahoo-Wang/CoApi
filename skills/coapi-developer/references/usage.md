# CoApi Usage Patterns

Load this reference when creating client interfaces, dependency snippets, application configuration, or
load-balanced examples.

## Contents

- [Dependency](#dependency)
- [Define The API Contract](#define-the-api-contract)
- [Direct URL Client](#direct-url-client)
- [Service Discovery Client](#service-discovery-client)
- [Load-Balanced URL Or Annotation](#load-balanced-url-or-annotation)
- [Shared Provider And Consumer Contract](#shared-provider-and-consumer-contract)
- [Config-Resolved Client](#config-resolved-client)
- [Client Mode](#client-mode)
- [Per-Client Base URL Override](#per-client-base-url-override)
- [Per-Client Load-Balanced Override](#per-client-load-balanced-override)
- [Per-Client Filters And Interceptors](#per-client-filters-and-interceptors)
- [Explicit Registration](#explicit-registration)
- [Dynamic URI](#dynamic-uri)

## Dependency

```kotlin
implementation("me.ahoo.coapi:coapi-spring-boot-starter")
```

Use the published artifact `coapi-spring-boot-starter`; the repository module is named
`spring-boot-starter`, but artifacts are published with the `coapi-` prefix.

The starter does not bring a client builder. Add the one for the client mode (Spring Boot 4):

```kotlin
implementation("org.springframework.boot:spring-boot-starter-webclient")  // REACTIVE (WebClient.Builder)
implementation("org.springframework.boot:spring-boot-starter-restclient") // SYNC (RestClient.Builder)
```

Without it, client creation fails with `NoSuchBeanDefinitionException` for the builder.

## Define The API Contract

Use Spring `@HttpExchange` annotations on the interface. Return types guide the programming model:

- Reactive: `Flux<T>`, `Mono<T>`, or another `Publisher<T>`.
- Sync: plain JVM values such as `T`, `List<T>`, or `Unit`/`void`.

```kotlin
@HttpExchange("todo")
interface TodoApi {
    @GetExchange
    fun getTodo(): Flux<Todo>
}

data class Todo(val title: String)
```

## Direct URL Client

```kotlin
@CoApi(baseUrl = "\${github.url}")
interface GitHubApiClient {
    @GetExchange("repos/{owner}/{repo}/issues")
    fun getIssue(@PathVariable owner: String, @PathVariable repo: String): Flux<Issue>
}

data class Issue(val url: String)
```

```yaml
github:
  url: https://api.github.com
```

Since v2.2.0 the placeholder must resolve in the active environment — startup fails with
`Could not resolve placeholder 'github.url'` otherwise. Use `${name:default}` for an inline
fallback when a sensible default exists.

## Service Discovery Client

Use `serviceId` when the target is registered with service discovery. CoApi routes it through the
load-balanced URL path, then the backing `WebClient` or `RestClient` receives a normalized
`http://<serviceId>` base URL with `loadBalanced=true`.

```kotlin
@CoApi(serviceId = "user-service")
interface UserClient {
    @GetExchange("/users/{id}")
    fun getUser(@PathVariable id: String): Mono<User>

    @GetExchange("/users")
    fun listUsers(): Flux<User>
}

data class User(val id: String, val name: String)
```

Add load-balancer support:

```kotlin
implementation("org.springframework.cloud:spring-cloud-starter-loadbalancer")
```

## Load-Balanced URL Or Annotation

Use an `lb://` URL when the service name belongs in configuration-like annotation data. During
definition parsing, CoApi normalizes it to `http://<serviceId>` and marks the client load-balanced:

```kotlin
@CoApi(baseUrl = "lb://order-service")
interface OrderClient
```

Use `@LoadBalanced` when the annotation should explicitly request load-balanced wiring:

```kotlin
@CoApi(baseUrl = "https://order-service")
@LoadBalanced
interface OrderClient {
    @GetExchange("/orders/{id}")
    fun getOrder(@PathVariable id: String): Order
}
```

## Shared Provider And Consumer Contract

Put the shared API interface in a common module, implement it on the provider, and extend it on the
consumer client.

```kotlin
@HttpExchange("todo")
interface TodoApi {
    @GetExchange
    fun getTodo(): Flux<Todo>
}

@CoApi(serviceId = "provider-service")
interface TodoClient : TodoApi

@RestController
class TodoController : TodoApi {
    override fun getTodo(): Flux<Todo> =
        Flux.range(1, 10).map { Todo("todo-$it") }
}
```

## Config-Resolved Client

When no URL belongs in source code, leave `@CoApi` empty and configure the named client externally.

```kotlin
@CoApi
interface ConfigResolvedClient {
    @GetExchange("/users")
    fun getUsers(): Flux<User>
}
```

```yaml
coapi:
  clients:
    ConfigResolvedClient:
      base-url: https://api.example.com
```

The configuration key is the client name: the `@CoApi(name = "...")` attribute when set, otherwise
the interface simple name. Setting a custom `name` changes the key.

## Client Mode

```yaml
coapi:
  mode: AUTO # AUTO | REACTIVE | SYNC
```

Use `REACTIVE` for `WebClient`, `SYNC` for `RestClient`, and `AUTO` when classpath inference is
acceptable.

## Per-Client Base URL Override

`coapi.clients.<name>.base-url` overrides the normalized URL derived from `@CoApi(baseUrl)`,
`serviceId`, or `lb://...` when the HTTP client factory builds the backing client.

```yaml
coapi:
  clients:
    GitHubApiClient:
      base-url: https://api.github.com
```

## Per-Client Load-Balanced Override

`coapi.clients.<name>.load-balanced` is a three-state override: `true` forces load-balanced wiring,
`false` forces a direct connection (disable load balancing for a `serviceId`/`lb://` client in a
specific environment, also stripping inherited Spring Cloud LB filters/interceptors from a cloned
`@LoadBalanced` primary builder), and unset follows a configured `base-url` (load balanced only if
it is `lb://`), else the annotation.

```yaml
coapi:
  clients:
    UserClient:
      load-balanced: false
      base-url: http://user-service.prod.internal:8080
```

## Per-Client Filters And Interceptors

Reference `ExchangeFilterFunction` (reactive) or `ClientHttpRequestInterceptor` (sync) beans by bean name
or type. Only the list for the active mode is used. Load-balanced clients get the Spring Cloud
load-balancer filter/interceptor automatically, so do not add it here.

```yaml
coapi:
  clients:
    UserClient:
      reactive:
        filter:
          names:
            - userAuthFilter
      sync:
        interceptor:
          types:
            - com.example.UserAuthInterceptor
```

## Explicit Registration

Use `@EnableCoApi` when auto-scanning does not cover the client package.

```kotlin
@EnableCoApi(
    clients = [
        GitHubApiClient::class,
        UserClient::class,
        TodoClient::class
    ]
)
@SpringBootApplication
class ConsumerApplication
```

Client names must be unique across the application (v2.2.0): two interfaces that resolve to the
same name — identical custom `name`, or identical simple names in different packages — fail startup
with the conflicting types listed. Assign distinct `@CoApi(name = "...")` when simple names collide.

## Dynamic URI

Accept `URI` or `UriBuilderFactory` in the interface method when the target is fully dynamic.

```kotlin
@CoApi
interface UriApiClient {
    @GetExchange
    fun getIssueByUri(uri: URI): Flux<Issue>

    @GetExchange
    fun getIssue(
        uriBuilderFactory: UriBuilderFactory,
        @PathVariable owner: String,
        @PathVariable repo: String
    ): Flux<Issue>
}
```
