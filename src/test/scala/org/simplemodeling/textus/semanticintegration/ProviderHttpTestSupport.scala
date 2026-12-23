package org.simplemodeling.textus.semanticintegration

import cats.~>
import io.circe.Json
import java.nio.file.{Files, Path}
import java.time.{Duration, Instant}
import org.goldenport.Consequence
import org.goldenport.cncf.bootstrap.{BootstrapConfig, CncfBootstrap}
import org.goldenport.cncf.component.{Component, ComponentInstanceId}
import org.goldenport.cncf.context.{ExecutionContext, GlobalContext, GlobalRuntimeContext, RuntimeContext, ScopeContext}
import org.goldenport.cncf.log.LogBackendHolder
import org.goldenport.cncf.unitofwork.{UnitOfWork, UnitOfWorkInterpreter, UnitOfWorkOp}
import org.goldenport.protocol.Protocol
import org.simplemodeling.textus.semanticintegration.runtime.spi.{ProviderExecutionControl, ProviderInvocation}
import scala.jdk.CollectionConverters.*
import scala.util.{Try, Using}

private[semanticintegration] object ProviderHttpTestSupport {
  def loopback[A](origins: Vector[String], methods: Vector[String])(run: ExecutionContext => A): A = {
    require(origins.forall(_.matches("http://127\\.0\\.0\\.1:[0-9]+")))
    admitted(origins, methods)(run)
  }

  def invocation(context: ExecutionContext): ProviderInvocation =
    ProviderInvocation(
      new ProviderExecutionControl {
        def currentInstant: Instant = Instant.parse("2026-07-21T00:00:00Z")
        def awaitDelay(duration: Duration): Consequence[Unit] = Consequence.unit
      },
      context
    )

  def admitted[A](origins: Vector[String], methods: Vector[String])(run: ExecutionContext => A): A =
    synchronized {
      val previous = GlobalRuntimeContext.current
      val previousContext = Try(GlobalContext.globalContext).toOption
      val previousLog = LogBackendHolder.backend
      val root = Files.createDirectories(Path.of("target", "sie-http-tests").toAbsolutePath.normalize())
      val cwd = Files.createTempDirectory(root, "episode-")
      try {
        val plan = Json.obj(
          "schema" -> Json.fromString("cncf.runtime-http-execution.v1"),
          "baseUrl" -> Json.fromString(origins.head + "/"),
          "limits" -> Json.obj(
            "connectTimeoutMillis" -> Json.fromInt(2000),
            "readTimeoutMillis" -> Json.fromInt(2000),
            "responseBytes" -> Json.fromInt(1024 * 1024)
          ),
          "grants" -> Json.arr(Json.obj(
            "componentId" -> Json.fromString(SemanticIntegrationEngineComponent.name),
            "origins" -> Json.arr(origins.distinct.map(Json.fromString)*),
            "methods" -> Json.arr(methods.map(Json.fromString)*)
          ))
        )
        val config = Files.createDirectory(cwd.resolve(".textus")).resolve("config.json")
        Files.writeString(config, Json.obj(
          "textus.subsystem.http-execution.plan" -> Json.fromString(plan.noSpaces)
        ).noSpaces)
        val descriptor = cwd.resolve("test.yaml")
        Files.writeString(descriptor,
          """kind: test-descriptor
            |execution:
            |  profile: controlled
            |  key: sie-http
            |  time:
            |    mode: manual
            |    start-at: '2026-07-21T00:00:00Z'
            |  random:
            |    mode: seeded
            |    seed: sie-http
            |  ids:
            |    mode: deterministic
            |  scheduler:
            |    mode: manual
            |  ordering:
            |    mode: deterministic
            |""".stripMargin)
        val args = Array(
          s"--textus.test.descriptor=$descriptor",
          s"--textus.test.home.path=${cwd.resolve("home")}",
          "--textus.test.home.inherit.runtime=false",
          "--textus.test.home.inherit.repositories=false",
          "--textus.test.home.inherit.local-data=false",
          "--no-default-components"
        )
        val handle = CncfBootstrap.initialize(BootstrapConfig(cwd = cwd, args = args)).TAKE
        try run(_context(handle.subsystem.globalRuntimeContext))
        finally handle.close()
      } finally {
        GlobalRuntimeContext.current = previous
        previousContext.foreach(GlobalContext.set)
        previousLog.foreach(LogBackendHolder.install)
        Using.resource(Files.walk(cwd)) { paths =>
          paths.iterator().asScala.toVector.sortBy(_.getNameCount).reverse.foreach(Files.delete)
        }
      }
    }

  private def _context(host: ScopeContext): ExecutionContext = {
    val owner = SemanticIntegrationEngineComponent.componentId
    val component = Component.create(owner.name, owner, ComponentInstanceId.default(owner), Protocol.empty)
    lazy val context: ExecutionContext = ExecutionContext.create(runtime).withScope(component.scopeContext)
    lazy val transaction = new UnitOfWork(context)
    lazy val interpreter = new (UnitOfWorkOp ~> Consequence) {
      def apply[A](operation: UnitOfWorkOp[A]): Consequence[A] =
        new UnitOfWorkInterpreter(transaction).interpret(operation)
    }
    lazy val runtime: RuntimeContext = new RuntimeContext(
      core = RuntimeContext.core(
        name = "sie-provider-http-test",
        parent = Some(host),
        observabilitycontext = host.observabilityContext
      ),
      unitOfWorkSupplier = () => transaction,
      unitOfWorkInterpreterFn = interpreter,
      commitAction = work => { val _ = work.commit() },
      abortAction = work => { val _ = work.rollback() },
      disposeAction = _ => (),
      token = "sie-provider-http-test"
    )
    component.withScopeContext(runtime)
    context
  }
}
