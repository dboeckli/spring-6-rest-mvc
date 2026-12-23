package ch.dboeckli.spring.restmvc.rest.controller;

import ch.dboeckli.spring.restmvc.service.BeerOrderService;
import ch.guru.springframework.spring6restmvcapi.dto.BeerOrderDTO;
import ch.guru.springframework.spring6restmvcapi.dto.create.BeerOrderCreateDTO;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class BeerOrderControllerTest {

    @Test
    void createBeerOrderInitializesEmptyLinesWhenNull() {
        BeerOrderService beerOrderService = mock(BeerOrderService.class);
        BeerOrderController controller = new BeerOrderController(beerOrderService);
        ReflectionTestUtils.setField(controller, "requestPath", "/api/v1/beerOrder");

        UUID beerOrderId = UUID.randomUUID();
        BeerOrderDTO responseDto = BeerOrderDTO.builder().id(beerOrderId).build();
        given(beerOrderService.saveNewBeerOrder(any(BeerOrderCreateDTO.class))).willReturn(responseDto);

        BeerOrderCreateDTO request = BeerOrderCreateDTO.builder()
            .customerId(UUID.randomUUID())
            .customerRef("ref")
            .build();
        request.setBeerOrderLines(null);
        assertThat(request.getBeerOrderLines()).isNull();

        var response = controller.createBeerOrder(request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isSameAs(responseDto);
        assertThat(response.getHeaders().getFirst(HttpHeaders.LOCATION))
            .isEqualTo("/api/v1/beerOrder/getBeerOrderyById/" + beerOrderId);
        ArgumentCaptor<BeerOrderCreateDTO> captor = ArgumentCaptor.forClass(BeerOrderCreateDTO.class);
        verify(beerOrderService).saveNewBeerOrder(captor.capture());
        assertThat(captor.getValue().getBeerOrderLines()).isEmpty();
    }

}
