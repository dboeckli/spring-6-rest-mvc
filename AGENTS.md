# AGENTS.md

Spring Boot 4 (parent 4.1.0) / Spring Framework 6 REST MVC backend on **Java 25** (enforced by the
maven-enforcer plugin). Single Maven module, package `ch.dboeckli.spring.restmvc`. It is an OAuth2
JWT resource server exposing a Beer / Customer / BeerOrder REST API.

## Build & test commands

- Full build: `./mvnw clean verify` — format checks, unit (`*Test`, surefire) + IT (`*IT`, failsafe)
  tests, Helm lint/template, OpenAPI generation. `./mvnw verify` also runs the unit tests.
- Unit tests only: `./mvnw test`. Single test: `./mvnw test -Dtest=BeerControllerTest#methodName`.
- `./mvnw clean install` additionally builds the Docker image and packages the Helm chart into
  `target/helm/repo/`. Skip the Docker build with `-Dskip.docker.build=true`.
- `-Dskip.start.stop.springboot=true` skips the in-build app boot (spring-boot:start/stop) and the
  springdoc OpenAPI generation that depends on it.
- Start locally: `./mvnw spring-boot:run` (app on `:8081`).

After changing code, always verify: run the relevant Maven goal above and report its output
(evidence, not just "done").

## Sandbox build quirk (background)

This sandbox mounts the repo via filesystem passthrough, which blocks symlinks — Spotless's
`npm install` (prettier) would fail with `EPERM` unless npm skips bin links. The sandbox kit sets
`npm_config_bin_links=false` globally (`spec.yaml` → `environment.variables`), so no manual export
is needed here. On a normal host (Windows/CI) this does not apply either.

## Formatting is enforced (fails the `validate` phase)

- Java: Spring Java Format → fix with `./mvnw spring-javaformat:apply`.
- Everything else (pom.xml, `**/*.md`, json, `src/main/resources/application*.yaml`, `**/*.sh`):
  Spotless → fix with `./mvnw spotless:apply`.
- Spotless flexmark also formats markdown, so this file and any `.md` edits must stay flexmark-clean;
  run `./mvnw spotless:apply` after editing markdown.

## External dependency gotcha

- All DTOs (`BeerDTO`, `BeerStyle`, `OrderPlacedEvent`, ...) come from the external module
  `ch.dboeckli.guru.springframework:spring-6-rest-mvc-api` (package `ch.guru.springframework.spring6restmvcapi`),
  resolved from GitHub Packages (`maven.pkg.github.com`). Without a PAT in `~/.m2/settings.xml`
  (server id `github`) the build cannot resolve dependencies.

## Test conventions

- Naming matters: `*Test` = unit (surefire), `*IT` = integration (failsafe). A `*Test` class will
  not run during `verify`'s failsafe phase and vice versa.
- Controller unit tests: `@WebMvcTest` + `@Import(SpringSecurityConfigRest.class)` +
  `@ActiveProfiles("test")`. Authenticate with a mocked JWT
  (`SecurityMockMvcRequestPostProcessors.jwt()` with scopes `message.read`/`message.write`); use
  `httpBasic(wrong...)` to assert 401.
- Mutating ITs are `@SpringBootTest` + `@ActiveProfiles("test")` + `@Transactional @Rollback(true)`
  so tests do not pollute each other.
- `verify` needs **Docker with Compose V2**: ITs start the required services from `compose.yaml` via
  Testcontainers `ComposeContainer` (`ComposeTestSupport`, isolated project per class, dynamic host
  ports and Kafka/Auth-Server properties). H2-based ITs ignore `mysql`; `MySqlIT`/`MySql2IT` use
  Testcontainers `MySQLContainer`. `spring.docker.compose.skip.in-tests: true` is set in the main
  configs; tests must not use `spring.docker.compose.*`.
- The Kafka test (`OrderPlacedListenerTest`) uses `@EmbeddedKafka` + profile `embedded_kafka_test`
  (no Compose startup) and is designed to run last.
- A custom `TestClassOrderer` sorts test classes (unit → IT → Kafka test last) and `LocaleExtension`
  is auto-registered to force `Locale.US`. Do not add a global locale again.
- Bean-validation message order is nondeterministic, so tests assert with `Matchers.either(...)`.

## Architecture

- Layered flow: `rest/controller` → `service` (interface + `*JpaImpl`, marked `@Primary`) →
  `repository` → `entity`.
- Legacy `*ServiceImpl` classes are still `@Service` beans but serve as test fixtures only (unit
  tests instantiate them directly); do not wire them into controllers.
- Mappers are MapStruct with the Lombok binding (`-Amapstruct.defaultComponentModel=spring`);
  generated sources land in `target/generated-sources`.
- Spring application events (`event/events` + `event/listener`) and Kafka (topics in `KafkaConfig`)
  decouple Beer write operations from side effects.
- Endpoint base paths are config-driven (`controllers.beer-controller.request-path` etc.), not
  hardcoded — keep them in `application*.yaml` and bind via `@Value`.
- Security (`SpringSecurityConfigRest`): swagger, h2-console and actuator are `permitAll`; everything
  else requires a JWT with issuer `http://localhost:9000`.

## Running locally

- Default profile: `spring.docker.compose` auto-starts `compose.yaml` with Compose profile `app`
  (Kafka + auth-server + drink microservices; no MySQL) on boot; the app uses in-memory H2.
  Auth-server must be reachable on `:9000` for the app to start cleanly.
- Profile `mysql`: activates Compose profiles `app` + `mysql` (adds MySQL) and enables Flyway; DDL is
  validated against `db/migration` scripts.
- Build OpenAPI generation: `spring-boot:start` uses Spring profile `openapi`
  (`application-openapi.yaml`): activates no Compose services, disables Kafka listeners/admin
  auto-create, and excludes `BootstrapData`/`KafkaHealthIndicator`; no containers are started.
- Manual API testing: IntelliJ HTTP files in `restRequest/` with environments in
  `http-client.env.json` (`local` 8081, `k8s` 30081); client-credentials `messaging-client`/`secret`.

## Deploy / CI

- Deployment is Helm-only: chart in `helm-charts/`, packaged to `target/helm/repo/`, release name =
  artifactId, namespace `spring-6-rest-mvc`. The README's raw `kubectl` flow references a `k8s/`
  source dir that no longer exists — ignore those sections.
- CI (`.github/workflows/`): `maven-build.yml` builds + deploys snapshots and triggers
  `deploy-and-test-cluster.yml`; `release.yml` runs `./mvnw release:prepare release:perform` on
  main/master only (version must be `-SNAPSHOT`); SonarCloud analysis runs in the `analyze` job.
- CI pins Helm `v4.3.2` via `azure/setup-helm@v5.1.0` before the first Helm call (runner default is
  Helm 3). The sandbox kit ships Helm 4 as `helm`, so `-Dhelm.executable=helm4` is no longer needed.
- Dependency updates are managed via `.github/dependabot.yml` and `.github/renovate.json`; validate
  changes with `renovate-config-validator`.

