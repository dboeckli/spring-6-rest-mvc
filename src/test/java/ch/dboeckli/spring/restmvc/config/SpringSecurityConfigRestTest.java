package ch.dboeckli.spring.restmvc.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.SupplierJwtDecoder;

import java.io.IOException;
import java.net.InetSocketAddress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpringSecurityConfigRestTest {

    @Test
    void jwtDecoderIsLazyAndFailsWhenIssuerMetadataIsUnavailable() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();

        try {
            SpringSecurityConfigRest config = new SpringSecurityConfigRest(
                    new SpringSecurityConfigRest.AllowedOriginConfig());
            JwtDecoder decoder = config.jwtDecoder("http://127.0.0.1:" + server.getAddress().getPort());

            assertThat(decoder).isInstanceOf(SupplierJwtDecoder.class);
            assertThatThrownBy(() -> decoder.decode("not-a-jwt")).isInstanceOf(RuntimeException.class);
        }
        finally {
            server.stop(0);
        }
    }

}
