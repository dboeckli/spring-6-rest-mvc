# Spring 6 REST MVC

[![Maven Build](https://github.com/dboeckli/spring-6-rest-mvc/actions/workflows/maven-build.yml/badge.svg)](https://github.com/dboeckli/spring-6-rest-mvc/actions/workflows/maven-build.yml)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=dboeckli_spring-6-rest-mvc&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=dboeckli_spring-6-rest-mvc)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=dboeckli_spring-6-rest-mvc&metric=coverage)](https://sonarcloud.io/summary/new_code?id=dboeckli_spring-6-rest-mvc)
[![Maintainability Rating](https://sonarcloud.io/api/project_badges/measure?project=dboeckli_spring-6-rest-mvc&metric=sqale_rating)](https://sonarcloud.io/summary/new_code?id=dboeckli_spring-6-rest-mvc)
[![Reliability Rating](https://sonarcloud.io/api/project_badges/measure?project=dboeckli_spring-6-rest-mvc&metric=reliability_rating)](https://sonarcloud.io/summary/new_code?id=dboeckli_spring-6-rest-mvc)
[![Security Rating](https://sonarcloud.io/api/project_badges/measure?project=dboeckli_spring-6-rest-mvc&metric=security_rating)](https://sonarcloud.io/summary/new_code?id=dboeckli_spring-6-rest-mvc)

Spring Boot 4 / Spring Framework 6 REST MVC backend exposing a Beer, Customer, and Beer-Order REST API
secured as an OAuth2 resource server. It acts as the **order service** in a distributed
drink-preparation saga: once an order is placed it splits drink requests over Kafka, which are
prepared by three drink microservices that report back via `drink.prepared`.

The saga spans four repositories:

- [spring-6-rest-mvc](https://github.com/dboeckli/spring-6-rest-mvc) — this order service (REST API + order workflow)
- [spring-6-cold-micro-service](https://github.com/dboeckli/spring-6-cold-micro-service) — prepares cold drinks (`drink.request.cold`)
- [spring-6-cool-micro-service](https://github.com/dboeckli/spring-6-cool-micro-service) — prepares cool drinks (`drink.request.cool`)
- [spring-6-icecold-micro-service](https://github.com/dboeckli/spring-6-icecold-micro-service) — prepares ice-cold drinks (`drink.request.icecold`)

## Architecture Overview

```mermaid
graph LR
    Client(["💻 Client"])

    subgraph Auth ["OAuth2"]
        AuthServer["Spring Auth Server\n:9000"]
    end

    subgraph Backends ["Backend Services"]
        MVC["Spring MVC\n:8081"]
    end

    subgraph Messaging ["Messaging"]
        Kafka[("Kafka\n:9092")]
    end

    subgraph Drinks ["Drink Microservices"]
        Cold["spring-6-cold-micro-service\n(ColdListener)"]
        Cool["spring-6-cool-micro-service\n(CoolListener)"]
        IceCold["spring-6-icecold-micro-service\n(IceColdListener)"]
    end

    subgraph Databases ["Databases"]
        MySQL[("MySQL")]
        H2[("H2\nIn-Memory")]
    end

    AuthServer -->|"issues JWT"| Client
    Client <-->|"HTTP (Bearer JWT)"| MVC
    MVC -->|"validates JWT"| AuthServer
    MVC <--> MySQL
    MVC <--> H2
    MVC <-->|"order.placed"| Kafka
    MVC -->|"drink.request.cold\n(GOSE, WHEAT)"| Kafka
    MVC -->|"drink.request.cool\n(STOUT, PORTER, ALE, IPA, PALE_ALE)"| Kafka
    MVC -->|"drink.request.icecold\n(LAGER, SAISON)"| Kafka
    Kafka -->|"drink.request.cold"| Cold
    Kafka -->|"drink.request.cool"| Cool
    Kafka -->|"drink.request.icecold"| IceCold
    Cold -->|"drink.prepared"| Kafka
    Cool -->|"drink.prepared"| Kafka
    IceCold -->|"drink.prepared"| Kafka
    Kafka -->|"drink.prepared"| MVC
```

Kafka topics (see `KafkaConfig`):

- `order.placed` — produced by `OrderPlacedListener`, consumed by `DrinkSplitterRouter`
- `drink.request.icecold` / `drink.request.cold` / `drink.request.cool` — produced by
  `DrinkSplitterRouter` per beer style and consumed by the matching drink microservice
- `drink.prepared` — produced by the drink microservices, consumed by `DrinkPreparedListener`, which
  marks the order line `COMPLETE`

## Database Schema

```mermaid
erDiagram
    customer {
        VARCHAR(36)  id PK
        VARCHAR(255) name
        VARCHAR(255) email
        DATETIME(6)  created_date
        DATETIME(6)  update_date
        INT          version
    }

    beer_order {
        VARCHAR(36)  id PK
        VARCHAR(36)  customer_id FK
        VARCHAR(255) customer_ref
        DATETIME(6)  created_date
        DATETIME(6)  last_modified_date
        BIGINT       version
    }

    beer_order_line {
        VARCHAR(36) id PK
        VARCHAR(36) beer_order_id FK
        VARCHAR(36) beer_id FK
        INT         order_quantity
        INT         quantity_allocated
        DATETIME(6) created_date
        DATETIME(6) last_modified_date
        BIGINT      version
    }

    beer {
        VARCHAR(36)   id PK
        VARCHAR(50)   beer_name
        SMALLINT      beer_style
        VARCHAR(255)  upc
        DECIMAL(38_2) price
        INT           quantity_on_hand
        DATETIME(6)   created_date
        DATETIME(6)   update_date
        INT           version
    }

    flyway_schema_history {
        INT           installed_rank PK
        VARCHAR(50)   version
        VARCHAR(200)  description
        VARCHAR(20)   type
        VARCHAR(1000) script
        INT           checksum
        VARCHAR(100)  installed_by
        TIMESTAMP     installed_on
        INT           execution_time
        TINYINT(1)    success
    }

    customer ||--o{ beer_order : "places"
    beer_order ||--o{ beer_order_line : "contains"
    beer ||--o{ beer_order_line : "ordered via"
```

## Prerequisites

|   Requirement   | Version  |
|-----------------|----------|
| Java            | 25       |
| Maven Wrapper   | included |
| Docker          | any      |
| Kubernetes/Helm | optional |

For the running application, the **OAuth2 auth-server must be reachable on port 9000**
(`localhost:9000`); it is started automatically via `compose.yaml` when using the default profile.
Integration tests start their required Compose services (including the auth-server) via Testcontainers
`ComposeContainer` on dynamic ports; Docker with Compose V2 is required.

## Profiles

|  Profile  |    Database    |  Flyway  |                Notes                 |
|-----------|----------------|----------|--------------------------------------|
| `default` | H2 (in-memory) | disabled | Schema via JPA; H2 console available |
| `mysql`   | MySQL (Docker) | enabled  | Requires `compose.yaml` services     |

## Build & Test

```bash
./mvnw clean verify          # full build: format check, unit + IT tests, JaCoCo, Helm lint/template
./mvnw clean install         # verify + build local Docker image + Helm package
./mvnw test                  # unit tests only (surefire, *Test)
./mvnw verify                # unit + integration tests (surefire + failsafe, *IT)
./mvnw test -Dtest=BeerControllerTest              # single test class
./mvnw test -Dtest=BeerControllerTest#methodName   # single test method
./mvnw spotless:apply        # auto-fix pom/markdown/json/yaml/shell formatting
./mvnw spring-javaformat:apply                     # auto-fix Java code style
```

> Formatting is enforced at build time. Run both `spotless:apply` and `spring-javaformat:apply`
> before committing if the build fails at the `validate` phase.

### Integration tests (Testcontainers)

- `*IT` tests start the needed services from `compose.yaml` via Testcontainers `ComposeContainer`
  (`ComposeTestSupport`): isolated Compose project per test class, dynamic host ports, dynamic
  Kafka/Auth-Server properties.
- H2-based integration tests ignore the `mysql` service; `MySqlIT`/`MySql2IT` use Testcontainers
  `MySQLContainer` directly.
- `OrderPlacedListenerTest` uses `@EmbeddedKafka` and requires no Compose services.
- Spring Boot Docker Compose is disabled in tests (`spring.docker.compose.skip.in-tests: true`); it
  remains active for local application runs.

## Sandbox (local dev environment)

The sandbox consists of the app (Spring Boot, port 8081) plus an auth-server (port 9000), Kafka and the
cold/cool/icecold drink micro-services, provided by `compose.yaml`. The services start automatically
via `spring.docker.compose.enabled=true` when the app boots, so usually one step is enough.

### Start the sandbox (opencode-sandbox-kit)

The sandbox is provisioned by the opencode-sandbox-kit and runs as a Docker container. It mounts this
repo, starts opencode, and connects the host-side IntelliJ, Kubernetes and Docker MCP servers via the
sbx MCP gateway (`--static-mcp idea,k8s,docker`).

Allow the kit source (Codeberg without cloning):

```powershell
sbx settings set kit.allowedSources --% "[\"docker.io/\",\"github.com/dboeckli/\",\"codeberg.org/dboeckli/\"]"
```

Start a new sandbox:

```powershell
sbx run docker.io/domboeckli/sbx-opencode:latest `
    --skills=off `
    --static-mcp idea,k8s,docker `
    . `
    "C:\development\maven-repo:ro"
```

### Verify

- Swagger UI: http://localhost:8081/swagger-ui/index.html
- OpenAPI json: http://localhost:8081/v3/api-docs
- H2 console: http://localhost:8081/h2-console

## Running Locally

Start the application via one of the two IntelliJ run configurations:

|         Run configuration          | Profile | Database |
|------------------------------------|---------|----------|
| `SpringRestMvcApplication With H2` | default | H2       |
| `SpringRestMvcApplication mysql`   | `mysql` | MySQL    |

Spring Boot Docker Compose auto-starts services from `compose.yaml` via Compose profiles:

- default profile (H2): Compose profile `app` — Kafka, auth-server + cold/cool/icecold micro-services
  (no MySQL container; the app uses in-memory H2).
- `mysql` profile: Compose profiles `app` + `mysql` — additionally starts the MySQL container.
- OpenAPI build (`spring-boot:start`): Spring profile `openapi` activates no Compose services, so no
  containers are started for `/v3/api-docs` generation.

### Endpoints

|   Resource   |                    Local                    |             Kubernetes (NodePort)              |
|--------------|---------------------------------------------|------------------------------------------------|
| Application  | http://localhost:8081                       | http://\<node-ip\>:30081                       |
| OpenAPI JSON | http://localhost:8081/v3/api-docs           | http://\<node-ip\>:30081/v3/api-docs           |
| OpenAPI YAML | http://localhost:8081/v3/api-docs.yaml      | http://\<node-ip\>:30081/v3/api-docs.yaml      |
| Swagger UI   | http://localhost:8081/swagger-ui/index.html | http://\<node-ip\>:30081/swagger-ui/index.html |
| H2 Console   | http://localhost:8081/h2-console            | http://\<node-ip\>:30081/h2-console            |
| Auth Server  | http://localhost:9000                       | —                                              |

H2 connection parameters are in `src/main/resources/application.yaml`.

### IntelliJ HTTP Client

The `restRequest/` folder contains IntelliJ HTTP request files for manual API testing:

|               File                |          Coverage           |
|-----------------------------------|-----------------------------|
| `beerControllerRequest.http`      | Beer CRUD endpoints         |
| `beerOrderControllerRequest.http` | Beer order endpoints        |
| `customerControllerRequest.http`  | Customer CRUD endpoints     |
| `actuator.http`                   | Actuator/health endpoints   |
| `authServerRequests.http`         | Auth-server token requests  |
| `openapi.http`                    | OpenAPI JSON/YAML endpoints |

Environments are configured in `restRequest/http-client.env.json`:

| Environment |     App port     | Auth-Server port |              Use for              |
|-------------|------------------|------------------|-----------------------------------|
| `local`     | 8081             | 9000             | Local run via IntelliJ run config |
| `k8s`       | 30081 (NodePort) | 30900 (NodePort) | Kubernetes deployment             |

Authentication uses OAuth2 Client Credentials (`messaging-client` / `secret`, scopes `message.read message.write`).
Select the environment in IntelliJ's HTTP client toolbar before running a request

## Kubernetes

Deployment goes into the **default** namespace when using raw manifests, or the **`spring-6-rest-mvc`** namespace when
using Helm.

### Generate ConfigMap for MySQL Init Script

When updating `src/scripts/mysql-init.sql`, regenerate the Kubernetes ConfigMap:

```powershell
kubectl create configmap mysql-init-script \
  --from-file=init.sql=src/scripts/mysql-init.sql \
  --dry-run=client -o yaml | Out-File -Encoding utf8 k8s/mysql-init-script-configmap.yaml
```

### Deploy with kubectl

```bash
# Apply all resources
kubectl apply -f target/k8s/

# Verify
kubectl get deployments -o wide
kubectl get pods -o wide

# Remove all resources
kubectl delete -f target/k8s/
```

### Deploy with Helm

After `./mvnw clean install`, a packaged chart is placed in `target/helm/repo/`.

```powershell
# Navigate to the chart directory
cd target/helm/repo

# Unpack the chart archive
$file = Get-ChildItem -Filter spring-6-rest-mvc-v*.tgz | Select-Object -First 1
tar -xvf $file.Name

# Install / upgrade
$APPLICATION_NAME = Get-ChildItem -Directory |
  Where-Object { $_.LastWriteTime -ge $file.LastWriteTime } |
  Select-Object -ExpandProperty Name
helm upgrade --install $APPLICATION_NAME ./$APPLICATION_NAME \
  --namespace spring-6-rest-mvc --create-namespace \
  --wait --timeout 5m --debug --render-subchart-notes
```

### Helm Operations

```powershell
# List pods
kubectl get pods -n spring-6-rest-mvc

# Logs (replace $POD with a pod name from the command above)
kubectl logs $POD -n spring-6-rest-mvc --all-containers

# Describe a pod ($POD_NAME: spring-6-rest-mvc or spring-6-rest-mvc-mysql)
kubectl describe pod $POD_NAME -n spring-6-rest-mvc

# Show endpoints
kubectl get endpoints -n spring-6-rest-mvc

# Helm status / test / uninstall
helm status $APPLICATION_NAME --namespace spring-6-rest-mvc
helm test   $APPLICATION_NAME --namespace spring-6-rest-mvc --logs
helm uninstall $APPLICATION_NAME --namespace spring-6-rest-mvc

# Remove all resources in the namespace
kubectl delete all --all -n spring-6-rest-mvc
```

### Debugging in Kubernetes

Spawn a temporary BusyBox shell for in-cluster diagnostics:

```powershell
kubectl run busybox-test --rm -it \
  --image=busybox:1.36 \
  --namespace=spring-6-rest-mvc \
  --command -- sh
```

Use the actuator endpoint to verify the application is healthy via NodePort **30081**.

## Credits

Many thanks to **John Thompson** ([@springframeworkguru](https://github.com/springframeworkguru), [springframework.guru](https://springframework.guru))
for his excellent Spring Framework / Spring Boot courses on Udemy.
