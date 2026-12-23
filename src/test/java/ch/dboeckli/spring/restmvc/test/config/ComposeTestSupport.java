package ch.dboeckli.spring.restmvc.test.config;

import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.Ports;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.util.TestSocketUtils;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.ComposeContainer;
import org.testcontainers.containers.ContainerState;

import java.io.File;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class ComposeTestSupport {

    public static final String MYSQL_SERVICE = "mysql";

    public static final int MYSQL_PORT = 3306;

    public static final String KAFKA_SERVICE = "kafka";

    public static final int KAFKA_PORT = 29092;

    public static final String AUTH_SERVER_SERVICE = "auth-server";

    public static final int AUTH_SERVER_PORT = 9000;

    public static final String COLD_MICROSERVICE_SERVICE = "cold-micro-service";

    public static final int COLD_MICROSERVICE_PORT = 8081;

    public static final String COOL_MICROSERVICE_SERVICE = "cool-micro-service";

    public static final int COOL_MICROSERVICE_PORT = 8082;

    public static final String ICECOLD_MICROSERVICE_SERVICE = "icecold-micro-service";

    public static final int ICECOLD_MICROSERVICE_PORT = 8080;

    public static final String BUSYBOX_SERVICE = "busybox";

    private static final String PROJECT_NAME = "spring-6-rest-mvc";

    private static final String COMPOSE_PROFILES_ENV = "COMPOSE_PROFILES";

    private static final String COMPOSE_PROFILES = "app,mysql";

    private static final String KAFKA_HOST_PORT_ENV = "KAFKA_HOST_PORT";

    private static final String KAFKA_ADVERTISED_HOST_ENV = "KAFKA_ADVERTISED_HOST";

    private static final String AUTH_SERVER_HOST_PORT_ENV = "AUTH_SERVER_HOST_PORT";

    private static final String AUTH_SERVER_ADVERTISED_HOST_ENV = "AUTH_SERVER_ADVERTISED_HOST";

    private static final String COLD_MICROSERVICE_HOST_PORT_ENV = "COLD_MICROSERVICE_HOST_PORT";

    private static final String COOL_MICROSERVICE_HOST_PORT_ENV = "COOL_MICROSERVICE_HOST_PORT";

    private static final String ICECOLD_MICROSERVICE_HOST_PORT_ENV = "ICECOLD_MICROSERVICE_HOST_PORT";

    private ComposeTestSupport() {
    }

    public static ComposeContainer composeContainer(Class<?> testClass) {
        Set<Integer> reservedPorts = new HashSet<>();
        String dockerHostIpAddress = DockerClientFactory.instance().dockerHostIpAddress();
        return new ComposeContainer(projectName(testClass), new File("compose.yaml"))
            .withEnv(COMPOSE_PROFILES_ENV, COMPOSE_PROFILES)
            .withEnv(KAFKA_HOST_PORT_ENV, String.valueOf(findAvailableTcpPort(reservedPorts)))
            .withEnv(KAFKA_ADVERTISED_HOST_ENV, dockerHostIpAddress)
            .withEnv(AUTH_SERVER_HOST_PORT_ENV, String.valueOf(findAvailableTcpPort(reservedPorts)))
            .withEnv(AUTH_SERVER_ADVERTISED_HOST_ENV, dockerHostIpAddress)
            .withEnv(COLD_MICROSERVICE_HOST_PORT_ENV, String.valueOf(findAvailableTcpPort(reservedPorts)))
            .withEnv(COOL_MICROSERVICE_HOST_PORT_ENV, String.valueOf(findAvailableTcpPort(reservedPorts)))
            .withEnv(ICECOLD_MICROSERVICE_HOST_PORT_ENV, String.valueOf(findAvailableTcpPort(reservedPorts)));
    }

    public static String projectName(Class<?> testClass) {
        String className = testClass.getSimpleName().replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
        return PROJECT_NAME + "-" + className;
    }

    public static String kafkaBootstrapServers(ComposeContainer composeContainer) {
        return DockerClientFactory.instance().dockerHostIpAddress() + ":"
                + mappedComposePort(composeContainer, KAFKA_SERVICE, KAFKA_PORT);
    }

    public static String authServerUrl(ComposeContainer composeContainer) {
        return "http://" + DockerClientFactory.instance().dockerHostIpAddress() + ":"
                + mappedComposePort(composeContainer, AUTH_SERVER_SERVICE, AUTH_SERVER_PORT);
    }

    public static void registerKafkaProperties(DynamicPropertyRegistry registry, ComposeContainer composeContainer) {
        registry.add("spring.kafka.bootstrap-servers", () -> kafkaBootstrapServers(composeContainer));
        registry.add("spring.kafka.admin.properties.bootstrap.servers", () -> kafkaBootstrapServers(composeContainer));
        registry.add("spring.kafka.consumer.bootstrap-servers", () -> kafkaBootstrapServers(composeContainer));
        registry.add("spring.kafka.producer.bootstrap-servers", () -> kafkaBootstrapServers(composeContainer));
    }

    public static void registerAuthServerProperties(DynamicPropertyRegistry registry,
            ComposeContainer composeContainer) {
        registry.add("security.auth-server-health-url", () -> authServerUrl(composeContainer));
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> authServerUrl(composeContainer));
        registry.add("security.authorization-url-for-openapi", () -> authServerUrl(composeContainer) + "/oauth2/auth");
        registry.add("security.token-url-for-openapi", () -> authServerUrl(composeContainer) + "/oauth2/token");
        registry.add("security.refresh-url-for-openapi",
                () -> authServerUrl(composeContainer) + "/oauth2/refresh-token");
    }

    public static void registerProperties(DynamicPropertyRegistry registry, ComposeContainer composeContainer) {
        registerKafkaProperties(registry, composeContainer);
        registerAuthServerProperties(registry, composeContainer);
    }

    private static int findAvailableTcpPort(Set<Integer> reservedPorts) {
        int port;
        do {
            port = TestSocketUtils.findAvailableTcpPort();
        }
        while (!reservedPorts.add(port));
        return port;
    }

    private static int mappedComposePort(ComposeContainer composeContainer, String serviceName, int containerPort) {
        ContainerState container = composeContainer.getContainerByServiceName(serviceName)
            .orElseThrow(() -> new IllegalStateException("Compose service not found: " + serviceName));
        Ports.Binding[] bindings = container.getContainerInfo()
            .getNetworkSettings()
            .getPorts()
            .getBindings()
            .get(new ExposedPort(containerPort));
        if (bindings == null || bindings.length == 0 || bindings[0] == null) {
            throw new IllegalStateException(
                    "No host port binding found for service " + serviceName + " port " + containerPort);
        }
        return Integer.parseInt(bindings[0].getHostPortSpec());
    }

}
