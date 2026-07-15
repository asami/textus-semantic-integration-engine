package org.simplemodeling.textus.semanticintegration

import java.time.{Duration, Instant}
import scala.collection.mutable.ArrayBuffer

import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.SemanticHttpResponse
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ChromaVectorDbConfig,
  ChromaVectorDbProvider,
  FusekiRdfDbConfig,
  FusekiRdfDbProvider,
  ProviderAuthentication,
  ProviderAuthenticationHeaders,
  ProviderAuthenticationScheme,
  ProviderCredentialReference,
  ProviderEndpointSecurityPolicy,
  ProviderExecutionControl,
  ProviderHttpRequest,
  ProviderHttpTransport,
  ProviderInvocation
}

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class ProviderAuthenticationSpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Provider authentication" should {
    "resolve opaque execution credentials" which {
      "creates bearer basic and API-key headers without exposing their references" in {
        Given("three opaque references and credentials behind one execution control")
        val control = new CredentialControl(Map(
          "textus.sie.provider-secret.bearer" -> "bearer-secret",
          "textus.sie.provider-secret.basic" -> "basic-secret",
          "textus.sie.provider-secret.api-key" -> "api-key-secret"
        ))
        val invocation = ProviderInvocation(control, ExecutionContext.create())
        val endpoint = ProviderEndpointSecurityPolicy.default
          .validate("http://127.0.0.1:9030", "Provider").TAKE
        val schemes = Vector(
          ProviderAuthenticationScheme.Bearer -> "textus.sie.provider-secret.bearer",
          ProviderAuthenticationScheme.Basic -> "textus.sie.provider-secret.basic",
          ProviderAuthenticationScheme.ApiKey -> "textus.sie.provider-secret.api-key"
        )

        When("each authentication binding is resolved immediately before its request")
        val headers = schemes.map { case (scheme, key) =>
          ProviderAuthenticationHeaders.forRequest(
            Some(_authentication(scheme, key)),
            endpoint,
            "http://127.0.0.1:9030/ds/query",
            "Provider",
            Some(invocation)
          ).TAKE
        }

        Then("each scheme produces only its defined outbound header")
        headers shouldBe Vector(
          Map("Authorization" -> "Bearer bearer-secret"),
          Map("Authorization" -> "Basic basic-secret"),
          Map("X-Api-Key" -> "api-key-secret")
        )
        ProviderCredentialReference.create("config-key/provider.bearer").isSuccess shouldBe false
      }

      "fails missing invalid and cross-origin credentials without resolving or reflecting secrets" in {
        Given("one missing credential and one credential containing a control character")
        val missingcontrol = new CredentialControl(Map.empty)
        val invalidcontrol = new CredentialControl(Map(
          "textus.sie.provider-secret.invalid" -> "secret\nvalue"
        ))
        val endpoint = ProviderEndpointSecurityPolicy.default
          .validate("http://127.0.0.1:9030", "Fuseki").TAKE
        val authentication = Some(_authentication(
          ProviderAuthenticationScheme.Bearer,
          "textus.sie.provider-secret.invalid"
        ))

        When("credential resolution is attempted for missing invalid and foreign-origin requests")
        val missing = ProviderAuthenticationHeaders.forRequest(
          authentication,
          endpoint,
          "http://127.0.0.1:9030/ds/query",
          "Fuseki",
          Some(ProviderInvocation(missingcontrol, ExecutionContext.create()))
        )
        val invalid = ProviderAuthenticationHeaders.forRequest(
          authentication,
          endpoint,
          "http://127.0.0.1:9030/ds/query",
          "Fuseki",
          Some(ProviderInvocation(invalidcontrol, ExecutionContext.create()))
        )
        val foreign = ProviderAuthenticationHeaders.forRequest(
          authentication,
          endpoint,
          "https://other.example/ds/query",
          "Fuseki",
          Some(ProviderInvocation(invalidcontrol, ExecutionContext.create()))
        )

        Then("stable failures omit the credential key and value and foreign origin resolves nothing")
        missing.display should include("credential is missing")
        invalid.display should include("credential is invalid")
        foreign.display should include("outside its configured origin")
        Vector(missing, invalid, foreign).foreach { result =>
          result.display should not include "provider-secret"
          result.display should not include "secret"
        }
        invalidcontrol.resolvedKeys shouldBe Vector("textus.sie.provider-secret.invalid")
      }
    }

    "bind credentials to provider transports" which {
      "injects provider-specific headers only on execution-aware Fuseki and Chroma calls" in {
        Given("authenticated providers with recording transports and resolved CNCF credentials")
        val control = new CredentialControl(Map(
          "textus.sie.provider-secret.fuseki" -> "fuseki-secret",
          "textus.sie.provider-secret.chroma" -> "chroma-secret"
        ))
        val invocation = ProviderInvocation(control, ExecutionContext.create())
        val rdftransport = new RecordingTransport(Vector(
          SemanticHttpResponse(200, """{"results":{"bindings":[]}}""")
        ))
        val vectortransport = new RecordingTransport(Vector(
          SemanticHttpResponse(200, EmbeddingSpecSupport.compatibleResponse("""{"results":[]}"""))
        ))
        val rdf = new FusekiRdfDbProvider(
          FusekiRdfDbConfig(authentication = Some(_authentication(
            ProviderAuthenticationScheme.Bearer,
            "textus.sie.provider-secret.fuseki"
          ))),
          rdftransport
        )
        val vector = new ChromaVectorDbProvider(
          ChromaVectorDbConfig(authentication = Some(_authentication(
            ProviderAuthenticationScheme.ApiKey,
            "textus.sie.provider-secret.chroma"
          ))),
          vectortransport
        )

        When("both execution-aware retrieval paths contact their providers")
        rdf.searchConcepts(invocation, "semantic", 3).TAKE
        vector.search(invocation, "semantic", None, Some(3)).TAKE

        Then("each request carries only its provider-owned credential header")
        rdftransport.requests.head.headers should contain(
          "Authorization" -> "Bearer fuseki-secret"
        )
        rdftransport.requests.head.headers.keySet should not contain "X-Api-Key"
        vectortransport.requests.head.headers should contain(
          "X-Api-Key" -> "chroma-secret"
        )
        vectortransport.requests.head.headers.keySet should not contain "Authorization"
      }

      "fails closed when authenticated providers are called without an execution context" in {
        Given("an authenticated Fuseki provider and no CNCF provider invocation")
        val transport = new RecordingTransport(Vector(
          SemanticHttpResponse(200, """{"results":{"bindings":[]}}""")
        ))
        val provider = new FusekiRdfDbProvider(
          FusekiRdfDbConfig(authentication = Some(_authentication(
            ProviderAuthenticationScheme.Bearer,
            "textus.sie.provider-secret.fuseki"
          ))),
          transport
        )

        When("the compatibility retrieval path is called directly")
        val result = provider.searchConcepts("semantic", 3)

        Then("the request fails before transport and does not expose its credential reference")
        result.isSuccess shouldBe false
        result.display should include("requires a CNCF execution context")
        result.display should not include "provider-secret"
        transport.requests shouldBe empty
      }

      "re-resolves credentials for each retry attempt" in {
        Given("a Chroma provider whose credential rotates after one transient response")
        val control = new RotatingCredentialControl(Vector("first-secret", "second-secret"))
        val invocation = ProviderInvocation(control, ExecutionContext.create())
        val transport = new RecordingTransport(Vector(
          SemanticHttpResponse(503, "transient"),
          SemanticHttpResponse(200, EmbeddingSpecSupport.compatibleResponse("""{"results":[]}"""))
        ))
        val provider = new ChromaVectorDbProvider(
          ChromaVectorDbConfig(authentication = Some(_authentication(
            ProviderAuthenticationScheme.Bearer,
            "textus.sie.provider-secret.chroma"
          ))),
          transport
        )

        When("the execution-aware query retries after its transient failure")
        provider.search(invocation, "semantic", None, Some(3)).TAKE

        Then("each attempt resolves and carries the current credential value")
        transport.requests.map(_.headers("Authorization")) shouldBe Vector(
          "Bearer first-secret",
          "Bearer second-secret"
        )
        control.resolutionCount shouldBe 2
      }
    }
  }

  private def _authentication(
    scheme: ProviderAuthenticationScheme,
    key: String
  ): ProviderAuthentication =
    ProviderAuthentication(
      scheme,
      ProviderCredentialReference.create(s"config-key/$key").TAKE
    )

  private class CredentialControl(credentials: Map[String, String])
    extends ProviderExecutionControl {
    private val _resolved_keys = ArrayBuffer.empty[String]

    def currentInstant: Instant = Instant.parse("2026-07-28T09:00:00Z")

    def awaitDelay(duration: Duration): Consequence[Unit] = Consequence.unit

    override def resolveCredential(configkey: String): Consequence[String] = {
      _resolved_keys += configkey
      Consequence.fromOption(
        credentials.get(configkey),
        "Credential is unavailable"
      )
    }

    def resolvedKeys: Vector[String] = _resolved_keys.toVector
  }

  private final class RotatingCredentialControl(credentials: Vector[String])
    extends ProviderExecutionControl {
    private var _resolution_count = 0

    def currentInstant: Instant = Instant.parse("2026-07-28T09:00:00Z")

    def awaitDelay(duration: Duration): Consequence[Unit] = Consequence.unit

    override def resolveCredential(configkey: String): Consequence[String] = {
      val value = credentials.lift(_resolution_count)
      _resolution_count += 1
      Consequence.fromOption(value, "Credential is unavailable")
    }

    def resolutionCount: Int = _resolution_count
  }

  private final class RecordingTransport(initial: Vector[SemanticHttpResponse])
    extends ProviderHttpTransport {
    private var _remaining = initial
    private val _requests = ArrayBuffer.empty[ProviderHttpRequest]

    def execute(request: ProviderHttpRequest): Consequence[SemanticHttpResponse] = {
      _requests += request
      _remaining.headOption match {
        case Some(response) =>
          _remaining = _remaining.tail
          Consequence.success(response)
        case None =>
          Consequence.stateInvalid("No recorded provider HTTP response remains")
      }
    }

    def requests: Vector[ProviderHttpRequest] = _requests.toVector
  }
}
