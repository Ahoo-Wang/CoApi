# CoApi Testing

Load this reference when writing or reviewing tests for CoApi clients, registrars, factory beans, or
Spring Boot auto-configuration.

## Contents

- [Repository Conventions](#repository-conventions)
- [Definition Parsing Unit Test](#definition-parsing-unit-test)
- [HTTP Client Factory Precedence Test](#http-client-factory-precedence-test)
- [ApplicationContextRunner Test](#applicationcontextrunner-test)
- [Spring Boot Integration Test](#spring-boot-integration-test)
- [MockK Client Test](#mockk-client-test)
- [Replacing a Client in a Spring Test](#replacing-a-client-in-a-spring-test)
- [Known Testing Pitfalls](#known-testing-pitfalls)
- [Coverage Checklist](#coverage-checklist)

## Repository Conventions

- Test framework: JUnit 5.
- Mocking: MockK.
- Prefer `me.ahoo.test.asserts.assert` for value assertions.
- For `ApplicationContextRunner` bean assertions, follow existing tests with `AssertionsForInterfaceTypes.assertThat(context)`.
- Useful commands:
  - `./gradlew :spring:test`
  - `./gradlew :spring-boot-starter:test`
  - `./gradlew :spring:test --tests "me.ahoo.coapi.spring.CoApiDefinitionTest"`

Import:

```kotlin
import me.ahoo.test.asserts.assert
import org.assertj.core.api.AssertionsForInterfaceTypes
```

## Definition Parsing Unit Test

Use `MockEnvironment` for annotation and property resolution.

```kotlin
class CoApiDefinitionTest {
    @Test
    fun toCoApiDefinitionIfServiceApi() {
        val coApiDefinition = MockServiceApi::class.java.toCoApiDefinition(MockEnvironment())

        coApiDefinition.loadBalanced.assert().isTrue()
        coApiDefinition.baseUrl.assert().isEqualTo("http://order-service")
    }
}

@CoApi(serviceId = "order-service")
interface MockServiceApi
```

## HTTP Client Factory Precedence Test

When testing final base URL selection, test the pure override rule — no Spring mocks needed. See
`spring/src/test/kotlin/me/ahoo/coapi/spring/client/ClientPropertiesTest.kt`.

```kotlin
class ClientPropertiesTest {
    private val definition = CoApiDefinition(
        name = "testClient",
        apiType = Any::class.java,
        baseUrl = "http://localhost:8080",
        loadBalanced = false
    )

    private fun properties(baseUrl: String = "", loadBalanced: Boolean? = null) = object : ClientProperties {
        override fun getBaseUri(coApiName: String): String = baseUrl
        override fun getLoadBalanced(coApiName: String): Boolean? = loadBalanced
    }

    @Test
    fun `lb scheme in configured base URL should be rewritten and imply load balancing`() {
        val resolved = properties(baseUrl = "lb://order-service").resolve(definition)
        resolved.baseUrl.assert().isEqualTo("http://order-service")
        resolved.loadBalanced.assert().isTrue()
    }
}
```

## ApplicationContextRunner Test

Use `ApplicationContextRunner` for auto-configuration and bean registration assertions.

```kotlin
class CoApiContextTest {
    @Test
    fun `should create reactive CoApi bean`() {
        ApplicationContextRunner()
            .withPropertyValues("github.url=https://api.github.com")
            .withBean(WebClientBuilderCustomizer::class.java, { WebClientBuilderCustomizer.NoOp })
            .withUserConfiguration(WebClientAutoConfiguration::class.java)
            .withUserConfiguration(EnableCoApiConfiguration::class.java)
            .run { context ->
                AssertionsForInterfaceTypes.assertThat(context)
                    .hasSingleBean(ReactiveHttpExchangeAdapterFactory::class.java)
                    .hasSingleBean(GitHubApiClient::class.java)
            }
    }
}

@EnableCoApi(clients = [GitHubApiClient::class])
class EnableCoApiConfiguration
```

## Spring Boot Integration Test

Use this style when the test should start the application context and exercise a real client bean.

```kotlin
@SpringBootTest
class ConsumerServerTest {
    @Autowired
    private lateinit var gitHubApiClient: GitHubApiClient

    @Test
    fun getIssueByGitHubApiClient() {
        gitHubApiClient.getIssue("Ahoo-Wang", "CoApi")
            .doOnNext { println(it) }
            .blockLast()
    }
}
```

## MockK Client Test

Mock generated client interfaces directly when the unit under test only depends on the contract.

```kotlin
@Test
fun `should mock CoApi client`() {
    val mockClient = mockk<GitHubApiClient>()
    every { mockClient.getIssue("owner", "repo") } returns Flux.just(Issue("url"))

    mockClient.getIssue("owner", "repo")
        .blockFirst()
        .assert()
        .isEqualTo(Issue("url"))
}
```

## Replacing a Client in a Spring Test

`@MockitoBean` and `@MockitoSpyBean` work on the client interface:

```kotlin
@SpringBootTest
class OrderServiceTest {
    @MockitoBean
    private lateinit var orderClient: OrderClient
}
```

With CoApi 3.1.0 and earlier they fail (`NoUniqueBeanDefinitionException`, or `there are no beans of
type ...`). There, declare the mock as a `@Primary` bean in a `@TestConfiguration` instead.

## Known Testing Pitfalls

Two fluent-assert facts confirmed against this repository:

1. **fluent-assert < 1.1.0 only**: chained assertions after `assertThrownBy` were misreported as
   type-check failures ("Expected T to be thrown, but was: T") because `assertThrownBy` pinned a
   sticky `describedAs` + `overridingErrorMessage` on the returned assert. Fixed in v1.1.0
   ([Ahoo-Wang/FluentAssert#99](https://github.com/Ahoo-Wang/FluentAssert/pull/99)); on 1.1.0+ the
   chained form below is the preferred style. On older versions, use the non-chained
   `assertThrownBy<T> { ... }` form or a try/catch, and suspect the message fragment when you see
   the phantom type error.
2. `assert(thrown)` in function-call form is ambiguous with the Kotlin stdlib `kotlin.assert(Boolean)`
   — overload resolution picks the stdlib function and fails to compile ("Boolean was expected").
   Version-independent; use `assertThrownBy` or assert on `thrown.message`/`thrown.cause` instead.

Preferred exception-assertion pattern on fluent-assert 1.1.0+:

```kotlin
@Test
fun shouldThrow() {
    assertThrownBy<IllegalStateException> {
        callUnderTest()
    }.hasMessageContaining("expected fragment")
        .hasCauseInstanceOf(IllegalArgumentException::class.java)
}
```

For "must not be called" expectations, use `verify(exactly = 0) { mock.call() }` (see
`BearerTokenFilterTest.filter_ContainsKey`).

## Coverage Checklist

For behavior changes, cover the smallest relevant layer:

- Annotation parsing or property precedence: unit test around `CoApiDefinition`.
- Registrar behavior: `ApplicationContextRunner`.
- Reactive vs sync mode selection: focused tests for `ClientMode` or adapter factory registration.
- Starter auto-configuration: `spring-boot-starter` tests.
- Example behavior: example module tests only when the public workflow changes.
- Property semantics (e.g. `load-balanced=false`): unit test the factory bean decision first, then
  one starter-module `ApplicationContextRunner` test with the real property string to cover the full
  binding chain — the key is the client *name* (`@CoApi` `name` or simple name), not the interface
  FQN.
- Startup-failure behaviors (duplicate names, unresolvable placeholders): assert the context
  `startupFailure` in an `ApplicationContextRunner` test; pin the error message so the right
  failure is being caught.
