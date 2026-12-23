package org.simplemodeling.textus.semanticintegration

import java.net.InetSocketAddress
import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.semanticintegration.runtime.{
  SemanticHttp,
  SemanticHttpResponse,
  SemanticRuntimeConfig
}
import org.simplemodeling.textus.semanticintegration.runtime.spi.{
  ProviderEndpointSecurityPolicy,
  SemanticProviderDescriptor,
  SemanticProviderFactory
}

/*
 * @since   Jul. 16, 2026
 * @version Jul. 16, 2026
 * @author  ASAMI, Tomoharu
 */
final class ProviderEndpointSecuritySpec
  extends AnyWordSpec
  with Matchers
  with GivenWhenThen {

  "Provider endpoint security policy" should {
    "authorize explicit outbound origins" which {
      "allows development loopback HTTP and allowlisted production HTTPS" in {
        Given("a policy with one explicit production origin and loopback development enabled")
        val policy = ProviderEndpointSecurityPolicy(
          allowedOrigins = Set("https://fuseki.example:443"),
          allowLoopbackHttp = true
        )

        When("loopback and production provider endpoints are validated")
        val loopback = policy.validate("http://127.0.0.1:9030", "Fuseki").TAKE
        val production = policy.validate("https://fuseki.example/provider", "Fuseki").TAKE

        Then("both are admitted with canonical diagnostic origins")
        loopback.origin shouldBe "http://127.0.0.1:9030"
        loopback.isLoopback shouldBe true
        production.origin shouldBe "https://fuseki.example"
        production.baseUrl shouldBe "https://fuseki.example/provider"
      }

      "rejects non-loopback HTTP and HTTPS origins absent from the allowlist" in {
        Given("the secure default policy without production origins")
        val policy = ProviderEndpointSecurityPolicy.default

        When("plain HTTP and unlisted HTTPS production endpoints are validated")
        val plaintext = policy.validate("http://fuseki.example/private", "Fuseki")
        val unlisted = policy.validate("https://fuseki.example/private", "Fuseki")

        Then("transport and origin policy both fail without exposing endpoint paths")
        plaintext.isSuccess shouldBe false
        plaintext.display should include("requires HTTPS")
        plaintext.display should not include "private"
        unlisted.isSuccess shouldBe false
        unlisted.display should include("outbound origin allowlist")
        unlisted.display should not include "private"
      }

      "does not classify loopback-shaped DNS names as local addresses" in {
        Given("plain HTTP endpoints whose DNS names begin with loopback text")
        val policy = ProviderEndpointSecurityPolicy.default

        When("the deceptive DNS endpoints are validated")
        val numericprefix = policy.validate("http://127.attacker.example", "Fuseki")
        val localhostsuffix = policy.validate("http://localhost.attacker.example", "Chroma")

        Then("both remain non-loopback and require HTTPS")
        numericprefix.isSuccess shouldBe false
        numericprefix.display should include("requires HTTPS")
        localhostsuffix.isSuccess shouldBe false
        localhostsuffix.display should include("requires HTTPS")
      }
    }

    "exclude embedded sensitive values" which {
      "rejects URI credentials, queries, and fragments without reflecting them" in {
        Given("provider endpoints containing embedded credentials and token-shaped URI data")
        val policy = ProviderEndpointSecurityPolicy(
          allowedOrigins = Set("https://provider.example")
        )

        When("each endpoint is validated")
        val credentials = policy.validate(
          "https://service-user:service-secret@provider.example/api",
          "Chroma"
        )
        val token = policy.validate(
          "https://provider.example/api?token=provider-secret#private",
          "Chroma"
        )

        Then("both fail and no submitted sensitive value enters the diagnostic")
        credentials.isSuccess shouldBe false
        credentials.display should include("embedded credentials")
        credentials.display should not include "service-user"
        credentials.display should not include "service-secret"
        token.isSuccess shouldBe false
        token.display should include("query or fragment")
        token.display should not include "provider-secret"
        token.display should not include "private"
      }

      "redacts provider HTTP failures to an origin-only target" in {
        Given("an HTTP failure associated with a credential-bearing URL")
        val response = SemanticHttpResponse(401, "provider response secret")

        When("the response is converted to the structured failure channel")
        val result = response.requireSuccess(
          "https://service-user:service-secret@provider.example/private?token=provider-secret"
        )

        Then("only the provider origin is observable")
        result.isSuccess shouldBe false
        result.display should include("https://provider.example")
        result.display should not include "service-user"
        result.display should not include "service-secret"
        result.display should not include "private"
        result.display should not include "provider response secret"
      }
    }

    "enforce the authorized request origin" which {
      "returns a redirect response without contacting its target" in {
        Given("a local provider endpoint that redirects to another resource")
        val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
        var targetcalls = 0
        server.createContext("/provider", new HttpHandler {
          def handle(exchange: HttpExchange): Unit = {
            exchange.getResponseHeaders.add("Location", "/target")
            exchange.sendResponseHeaders(307, -1)
            exchange.close()
          }
        })
        server.createContext("/target", new HttpHandler {
          def handle(exchange: HttpExchange): Unit = {
            targetcalls += 1
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
          }
        })
        server.start()

        try {
          When("SIE executes the provider request through the CNCF HTTP DSL")
          val port = server.getAddress.getPort
          val origin = s"http://127.0.0.1:$port"
          val response = ProviderHttpTestSupport.loopback(Vector(origin), Vector("GET")) { context =>
            SemanticHttp.get(s"$origin/provider", executioncontext = Some(context)).TAKE
          }

          Then("the redirect remains explicit and no unvalidated target request occurs")
          response.statusCode shouldBe 307
          targetcalls shouldBe 0
        } finally {
          server.stop(0)
        }
      }
    }

    "bind runtime provider selection" which {
      "derives one exact allowlist from both configured provider endpoints" in {
        Given("two configured HTTPS providers whose endpoints include deployment paths")
        val config = SemanticRuntimeConfig(
          rdfDb = "fuseki",
          vectorDb = "chroma",
          fusekiEndpoint = "https://fuseki.example/service",
          chromaEndpoint = "https://chroma.example/service"
        )

        When("runtime configuration produces a descriptor and provider set")
        val descriptor = config.toDescriptor
        val result = SemanticProviderFactory.create(descriptor)

        Then("only the configured origins admit both provider boundaries")
        descriptor.endpointSecurityPolicy.allowedOrigins shouldBe Set(
          "https://fuseki.example",
          "https://chroma.example"
        )
        result.map(_.rdfDb.name).toOption shouldBe Some("fuseki")
        result.map(_.vectorDb.name).toOption shouldBe Some("chroma")
      }
    }
  }
}
