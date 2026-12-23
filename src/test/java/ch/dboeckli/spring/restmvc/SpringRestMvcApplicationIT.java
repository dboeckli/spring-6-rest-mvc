package ch.dboeckli.spring.restmvc;

import ch.dboeckli.spring.restmvc.test.config.ComposeTestSupport;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.ComposeContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(useMainMethod = SpringBootTest.UseMainMethod.ALWAYS,
        properties = "spring.docker.compose.skip.in-tests=true")
@ActiveProfiles("test")
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Slf4j
class SpringRestMvcApplicationIT {

    @Container
    static final ComposeContainer COMPOSE_CONTAINER = ComposeTestSupport
        .composeContainer(SpringRestMvcApplicationIT.class)
        .withExposedService(ComposeTestSupport.MYSQL_SERVICE, ComposeTestSupport.MYSQL_PORT, Wait.forHealthcheck())
        .withExposedService(ComposeTestSupport.KAFKA_SERVICE, ComposeTestSupport.KAFKA_PORT, Wait.forHealthcheck())
        .withExposedService(ComposeTestSupport.AUTH_SERVER_SERVICE, ComposeTestSupport.AUTH_SERVER_PORT,
                Wait.forHttp("/actuator/health/readiness").forPort(ComposeTestSupport.AUTH_SERVER_PORT))
        .withExposedService(ComposeTestSupport.COLD_MICROSERVICE_SERVICE, ComposeTestSupport.COLD_MICROSERVICE_PORT,
                Wait.forHttp("/actuator/health/readiness").forPort(ComposeTestSupport.COLD_MICROSERVICE_PORT))
        .withExposedService(ComposeTestSupport.COOL_MICROSERVICE_SERVICE, ComposeTestSupport.COOL_MICROSERVICE_PORT,
                Wait.forHttp("/actuator/health/readiness").forPort(ComposeTestSupport.COOL_MICROSERVICE_PORT))
        .withExposedService(ComposeTestSupport.ICECOLD_MICROSERVICE_SERVICE,
                ComposeTestSupport.ICECOLD_MICROSERVICE_PORT,
                Wait.forHttp("/actuator/health/readiness").forPort(ComposeTestSupport.ICECOLD_MICROSERVICE_PORT))
        .waitingFor(ComposeTestSupport.BUSYBOX_SERVICE, Wait.forHealthcheck());

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        ComposeTestSupport.registerProperties(registry, COMPOSE_CONTAINER);
    }

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void contextLoads() {
        assertNotNull(applicationContext, "Application context should not be null");
        log.info("Testing Spring 6 Application {}", applicationContext.getApplicationName());
    }

}
