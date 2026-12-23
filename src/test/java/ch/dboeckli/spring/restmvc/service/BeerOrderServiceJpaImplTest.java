package ch.dboeckli.spring.restmvc.service;

import ch.dboeckli.spring.restmvc.entity.Beer;
import ch.dboeckli.spring.restmvc.entity.BeerOrder;
import ch.dboeckli.spring.restmvc.entity.BeerOrderLine;
import ch.dboeckli.spring.restmvc.entity.BeerOrderShipment;
import ch.dboeckli.spring.restmvc.entity.Customer;
import ch.dboeckli.spring.restmvc.mapper.BeerOrderMapper;
import ch.dboeckli.spring.restmvc.repository.BeerOrderRepository;
import ch.dboeckli.spring.restmvc.repository.BeerRepository;
import ch.dboeckli.spring.restmvc.repository.CustomerRepository;
import ch.dboeckli.spring.restmvc.rest.controller.NotFoundException;
import ch.guru.springframework.spring6restmvcapi.dto.BeerOrderDTO;
import ch.guru.springframework.spring6restmvcapi.dto.create.BeerOrderCreateDTO;
import ch.guru.springframework.spring6restmvcapi.dto.create.BeerOrderLineCreateDTO;
import ch.guru.springframework.spring6restmvcapi.dto.update.BeerOrderLineUpdateDTO;
import ch.guru.springframework.spring6restmvcapi.dto.update.BeerOrderShipmentUpdateDTO;
import ch.guru.springframework.spring6restmvcapi.dto.update.BeerOrderUpdateDTO;
import ch.guru.springframework.spring6restmvcapi.events.OrderPlacedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class BeerOrderServiceJpaImplTest {

    private BeerOrderRepository beerOrderRepository;

    private BeerRepository beerRepository;

    private CustomerRepository customerRepository;

    private BeerOrderMapper beerOrderMapper;

    private ApplicationEventPublisher applicationEventPublisher;

    private BeerOrderServiceJpaImpl beerOrderService;

    @BeforeEach
    void setUp() {
        beerOrderRepository = mock(BeerOrderRepository.class);
        beerRepository = mock(BeerRepository.class);
        customerRepository = mock(CustomerRepository.class);
        beerOrderMapper = mock(BeerOrderMapper.class);
        applicationEventPublisher = mock(ApplicationEventPublisher.class);
        beerOrderService = new BeerOrderServiceJpaImpl(beerOrderRepository, beerRepository, customerRepository,
                beerOrderMapper, applicationEventPublisher);
    }

    @Test
    void deleteBeerOrderRetriesAfterOptimisticLockingConflict() {
        UUID beerOrderId = UUID.randomUUID();
        given(beerOrderRepository.existsById(beerOrderId)).willReturn(true);
        willThrow(new ObjectOptimisticLockingFailureException(BeerOrder.class, beerOrderId)).willDoNothing()
            .given(beerOrderRepository)
            .deleteById(beerOrderId);

        assertThat(beerOrderService.deleteBeerOrder(beerOrderId)).isTrue();

        verify(beerOrderRepository, times(2)).deleteById(beerOrderId);
    }

    @Test
    void deleteBeerOrderReturnsFalseWhenNotFound() {
        UUID beerOrderId = UUID.randomUUID();
        given(beerOrderRepository.existsById(beerOrderId)).willReturn(false);

        assertThat(beerOrderService.deleteBeerOrder(beerOrderId)).isFalse();

        verify(beerOrderRepository, never()).deleteById(beerOrderId);
    }

    @Test
    void deleteBeerOrderSucceedsOnFirstAttempt() {
        UUID beerOrderId = UUID.randomUUID();
        given(beerOrderRepository.existsById(beerOrderId)).willReturn(true);

        assertThat(beerOrderService.deleteBeerOrder(beerOrderId)).isTrue();

        verify(beerOrderRepository).deleteById(beerOrderId);
    }

    @Test
    void deleteBeerOrderThrowsAfterAllRetriesFail() {
        UUID beerOrderId = UUID.randomUUID();
        given(beerOrderRepository.existsById(beerOrderId)).willReturn(true);
        willThrow(new ObjectOptimisticLockingFailureException(BeerOrder.class, beerOrderId)).given(beerOrderRepository)
            .deleteById(beerOrderId);

        assertThatThrownBy(() -> beerOrderService.deleteBeerOrder(beerOrderId))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("Unable to delete beer order")
            .hasCauseInstanceOf(OptimisticLockingFailureException.class);
        verify(beerOrderRepository, times(3)).deleteById(beerOrderId);
    }

    @Test
    void deleteBeerOrderThrowsWhenRetryInterrupted() {
        UUID beerOrderId = UUID.randomUUID();
        given(beerOrderRepository.existsById(beerOrderId)).willReturn(true);
        willThrow(new ObjectOptimisticLockingFailureException(BeerOrder.class, beerOrderId)).given(beerOrderRepository)
            .deleteById(beerOrderId);
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> beerOrderService.deleteBeerOrder(beerOrderId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Interrupted")
                .hasCauseInstanceOf(InterruptedException.class);
        }
        finally {
            Thread.interrupted();
        }
        verify(beerOrderRepository).deleteById(beerOrderId);
    }

    @Test
    void listBeerOrdersUsesDefaultPagingAndSort() {
        BeerOrder beerOrder = BeerOrder.builder().customerRef("REF").build();
        BeerOrderDTO dto = BeerOrderDTO.builder().id(UUID.randomUUID()).build();
        given(beerOrderRepository.findAll(any(PageRequest.class))).willReturn(new PageImpl<>(List.of(beerOrder)));
        given(beerOrderMapper.beerOrderToBeerOrderDto(beerOrder)).willReturn(dto);

        Page<BeerOrderDTO> result = beerOrderService.listBeerOrders(null, null);

        ArgumentCaptor<PageRequest> captor = ArgumentCaptor.forClass(PageRequest.class);
        verify(beerOrderRepository).findAll(captor.capture());
        assertThat(captor.getValue().getPageNumber()).isZero();
        assertThat(captor.getValue().getPageSize()).isEqualTo(BeerOrderServiceJpaImpl.DEFAULT_PAGE_SIZE);
        assertThat(captor.getValue().getSort().getOrderFor("customerRef")).isNotNull();
        assertThat(result.getContent()).containsExactly(dto);
    }

    @Test
    void listBeerOrdersUsesRequestedPageAndCapsMaximumPageSize() {
        given(beerOrderRepository.findAll(any(PageRequest.class))).willReturn(Page.empty());

        beerOrderService.listBeerOrders(3, BeerOrderServiceJpaImpl.MAX_PAGE_SIZE + 50);

        ArgumentCaptor<PageRequest> captor = ArgumentCaptor.forClass(PageRequest.class);
        verify(beerOrderRepository).findAll(captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(2);
        assertThat(captor.getValue().getPageSize()).isEqualTo(BeerOrderServiceJpaImpl.MAX_PAGE_SIZE);
    }

    @Test
    void listBeerOrdersAcceptsZeroPageAndRequestedPageSize() {
        given(beerOrderRepository.findAll(any(PageRequest.class))).willReturn(Page.empty());

        beerOrderService.listBeerOrders(0, 10);

        ArgumentCaptor<PageRequest> captor = ArgumentCaptor.forClass(PageRequest.class);
        verify(beerOrderRepository).findAll(captor.capture());
        assertThat(captor.getValue().getPageNumber()).isZero();
        assertThat(captor.getValue().getPageSize()).isEqualTo(10);
    }

    @Test
    void getBeerOrderByIdReturnsMappedDto() {
        UUID beerOrderId = UUID.randomUUID();
        BeerOrder beerOrder = BeerOrder.builder().id(beerOrderId).build();
        BeerOrderDTO dto = BeerOrderDTO.builder().id(beerOrderId).build();
        given(beerOrderRepository.findById(beerOrderId)).willReturn(Optional.of(beerOrder));
        given(beerOrderMapper.beerOrderToBeerOrderDto(beerOrder)).willReturn(dto);

        assertThat(beerOrderService.getBeerOrderById(beerOrderId)).contains(dto);
    }

    @Test
    void getBeerOrderByIdReturnsEmptyWhenNotFound() {
        UUID beerOrderId = UUID.randomUUID();
        given(beerOrderRepository.findById(beerOrderId)).willReturn(Optional.empty());

        assertThat(beerOrderService.getBeerOrderById(beerOrderId)).isEmpty();
    }

    @Test
    void saveNewBeerOrderCreatesOrderWithLines() {
        UUID customerId = UUID.randomUUID();
        UUID beerId = UUID.randomUUID();
        Customer customer = Customer.builder().id(customerId).name("Customer").build();
        Beer beer = Beer.builder().id(beerId).beerName("Beer").build();
        BeerOrderCreateDTO createDTO = BeerOrderCreateDTO.builder()
            .customerId(customerId)
            .customerRef("REF")
            .beerOrderLines(Set.of(BeerOrderLineCreateDTO.builder().beerId(beerId).orderQuantity(2).build()))
            .build();
        given(customerRepository.findById(customerId)).willReturn(Optional.of(customer));
        given(beerRepository.findById(beerId)).willReturn(Optional.of(beer));
        BeerOrder savedBeerOrder = BeerOrder.builder().id(UUID.randomUUID()).build();
        given(beerOrderRepository.save(any(BeerOrder.class))).willReturn(savedBeerOrder);
        BeerOrderDTO dto = BeerOrderDTO.builder().id(savedBeerOrder.getId()).build();
        given(beerOrderMapper.beerOrderToBeerOrderDto(savedBeerOrder)).willReturn(dto);

        assertThat(beerOrderService.saveNewBeerOrder(createDTO)).isSameAs(dto);

        ArgumentCaptor<BeerOrder> captor = ArgumentCaptor.forClass(BeerOrder.class);
        verify(beerOrderRepository).save(captor.capture());
        assertThat(captor.getValue().getCustomer()).isSameAs(customer);
        assertThat(captor.getValue().getCustomerRef()).isEqualTo("REF");
        assertThat(captor.getValue().getBeerOrderLines()).singleElement().satisfies(line -> {
            assertThat(line.getBeer()).isSameAs(beer);
            assertThat(line.getOrderQuantity()).isEqualTo(2);
        });
    }

    @Test
    void saveNewBeerOrderThrowsWhenCustomerNotFound() {
        UUID customerId = UUID.randomUUID();
        BeerOrderCreateDTO createDTO = BeerOrderCreateDTO.builder().customerId(customerId).build();
        given(customerRepository.findById(customerId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> beerOrderService.saveNewBeerOrder(createDTO)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void saveNewBeerOrderThrowsWhenBeerNotFound() {
        UUID customerId = UUID.randomUUID();
        UUID beerId = UUID.randomUUID();
        Customer customer = Customer.builder().id(customerId).name("Customer").build();
        BeerOrderCreateDTO createDTO = BeerOrderCreateDTO.builder()
            .customerId(customerId)
            .beerOrderLines(Set.of(BeerOrderLineCreateDTO.builder().beerId(beerId).orderQuantity(1).build()))
            .build();
        given(customerRepository.findById(customerId)).willReturn(Optional.of(customer));
        given(beerRepository.findById(beerId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> beerOrderService.saveNewBeerOrder(createDTO)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void editBeerOrderUpdatesLineCreatesShipmentAndPublishesEvent() {
        UUID orderId = UUID.randomUUID();
        UUID lineId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID beerId = UUID.randomUUID();
        Beer beer = Beer.builder().id(beerId).beerName("New Beer").build();
        Customer customer = Customer.builder().id(customerId).name("Customer").build();
        BeerOrderLine line = BeerOrderLine.builder()
            .id(lineId)
            .beer(Beer.builder().id(UUID.randomUUID()).beerName("Old Beer").build())
            .orderQuantity(1)
            .quantityAllocated(0)
            .build();
        BeerOrder beerOrder = BeerOrder.builder()
            .id(orderId)
            .customer(customer)
            .customerRef("old")
            .beerOrderLines(new HashSet<>(Set.of(line)))
            .build();
        BeerOrderUpdateDTO updateDTO = BeerOrderUpdateDTO.builder()
            .customerId(customerId)
            .customerRef("new")
            .beerOrderLines(Set.of(BeerOrderLineUpdateDTO.builder()
                .id(lineId)
                .beerId(beerId)
                .orderQuantity(3)
                .quantityAllocated(2)
                .build()))
            .beerOrderShipment(BeerOrderShipmentUpdateDTO.builder().trackingNumber("TRACK").build())
            .paymentAmount(BigDecimal.TEN)
            .build();
        BeerOrderDTO dto = BeerOrderDTO.builder().id(orderId).build();
        given(beerOrderRepository.findById(orderId)).willReturn(Optional.of(beerOrder));
        given(customerRepository.findById(customerId)).willReturn(Optional.of(customer));
        given(beerRepository.findById(beerId)).willReturn(Optional.of(beer));
        given(beerOrderRepository.save(beerOrder)).willReturn(beerOrder);
        given(beerOrderMapper.beerOrderToBeerOrderDto(beerOrder)).willReturn(dto);

        assertThat(beerOrderService.editBeerOrder(orderId, updateDTO)).isSameAs(dto);

        assertThat(beerOrder.getCustomerRef()).isEqualTo("new");
        assertThat(line.getBeer()).isSameAs(beer);
        assertThat(line.getOrderQuantity()).isEqualTo(3);
        assertThat(line.getQuantityAllocated()).isEqualTo(2);
        assertThat(beerOrder.getBeerOrderShipment()).isNotNull();
        assertThat(beerOrder.getBeerOrderShipment().getTrackingNumber()).isEqualTo("TRACK");
        ArgumentCaptor<OrderPlacedEvent> eventCaptor = ArgumentCaptor.forClass(OrderPlacedEvent.class);
        verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getBeerOrderDTO()).isSameAs(dto);
    }

    @Test
    void editBeerOrderUpdatesExistingShipmentWithoutPublishingEvent() {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Customer customer = Customer.builder().id(customerId).name("Customer").build();
        BeerOrderShipment shipment = BeerOrderShipment.builder().trackingNumber("OLD").build();
        BeerOrder beerOrder = BeerOrder.builder()
            .id(orderId)
            .customer(customer)
            .beerOrderLines(new HashSet<>())
            .beerOrderShipment(shipment)
            .build();
        BeerOrderUpdateDTO updateDTO = BeerOrderUpdateDTO.builder()
            .customerId(customerId)
            .customerRef("new")
            .beerOrderLines(Set.of())
            .beerOrderShipment(BeerOrderShipmentUpdateDTO.builder().trackingNumber("NEW").build())
            .build();
        BeerOrderDTO dto = BeerOrderDTO.builder().id(orderId).build();
        given(beerOrderRepository.findById(orderId)).willReturn(Optional.of(beerOrder));
        given(customerRepository.findById(customerId)).willReturn(Optional.of(customer));
        given(beerOrderRepository.save(beerOrder)).willReturn(beerOrder);
        given(beerOrderMapper.beerOrderToBeerOrderDto(beerOrder)).willReturn(dto);

        assertThat(beerOrderService.editBeerOrder(orderId, updateDTO)).isSameAs(dto);

        assertThat(shipment.getTrackingNumber()).isEqualTo("NEW");
        verify(applicationEventPublisher, never()).publishEvent(any());
    }

    @Test
    void editBeerOrderAddsNewLineWhenBeerIdIsNull() {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Beer beer = Beer.builder().id(UUID.randomUUID()).beerName("Beer").build();
        Customer customer = Customer.builder().id(customerId).name("Customer").build();
        BeerOrder beerOrder = BeerOrder.builder()
            .id(orderId)
            .customer(customer)
            .beerOrderLines(new HashSet<>())
            .build();
        BeerOrderUpdateDTO updateDTO = BeerOrderUpdateDTO.builder()
            .customerId(customerId)
            .beerOrderLines(Set.of(BeerOrderLineUpdateDTO.builder().orderQuantity(5).quantityAllocated(1).build()))
            .build();
        BeerOrderDTO dto = BeerOrderDTO.builder().id(orderId).build();
        given(beerOrderRepository.findById(orderId)).willReturn(Optional.of(beerOrder));
        given(customerRepository.findById(customerId)).willReturn(Optional.of(customer));
        given(beerRepository.findById(isNull())).willReturn(Optional.of(beer));
        given(beerOrderRepository.save(beerOrder)).willReturn(beerOrder);
        given(beerOrderMapper.beerOrderToBeerOrderDto(beerOrder)).willReturn(dto);

        assertThat(beerOrderService.editBeerOrder(orderId, updateDTO)).isSameAs(dto);

        assertThat(beerOrder.getBeerOrderLines()).singleElement().satisfies(line -> {
            assertThat(line.getBeer()).isSameAs(beer);
            assertThat(line.getOrderQuantity()).isEqualTo(5);
            assertThat(line.getQuantityAllocated()).isEqualTo(1);
        });
    }

    @Test
    void editBeerOrderThrowsWhenOrderNotFound() {
        UUID orderId = UUID.randomUUID();
        given(beerOrderRepository.findById(orderId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> beerOrderService.editBeerOrder(orderId, BeerOrderUpdateDTO.builder().build()))
            .isInstanceOf(NotFoundException.class);
    }

    @Test
    void editBeerOrderThrowsWhenCustomerNotFound() {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        BeerOrder beerOrder = BeerOrder.builder().id(orderId).beerOrderLines(new HashSet<>()).build();
        BeerOrderUpdateDTO updateDTO = BeerOrderUpdateDTO.builder().customerId(customerId).build();
        given(beerOrderRepository.findById(orderId)).willReturn(Optional.of(beerOrder));
        given(customerRepository.findById(customerId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> beerOrderService.editBeerOrder(orderId, updateDTO))
            .isInstanceOf(NotFoundException.class);
    }

    @Test
    void editBeerOrderThrowsWhenLineNotFound() {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID beerId = UUID.randomUUID();
        Customer customer = Customer.builder().id(customerId).name("Customer").build();
        BeerOrderLine existingLine = BeerOrderLine.builder().id(UUID.randomUUID()).build();
        BeerOrder beerOrder = BeerOrder.builder()
            .id(orderId)
            .customer(customer)
            .beerOrderLines(new HashSet<>(Set.of(existingLine)))
            .build();
        BeerOrderUpdateDTO updateDTO = BeerOrderUpdateDTO.builder()
            .customerId(customerId)
            .beerOrderLines(Set
                .of(BeerOrderLineUpdateDTO.builder().id(UUID.randomUUID()).beerId(beerId).orderQuantity(1).build()))
            .build();
        given(beerOrderRepository.findById(orderId)).willReturn(Optional.of(beerOrder));
        given(customerRepository.findById(customerId)).willReturn(Optional.of(customer));

        assertThatThrownBy(() -> beerOrderService.editBeerOrder(orderId, updateDTO))
            .isInstanceOf(NotFoundException.class);
    }

    @Test
    void editBeerOrderThrowsWhenBeerNotFound() {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID lineId = UUID.randomUUID();
        UUID beerId = UUID.randomUUID();
        Customer customer = Customer.builder().id(customerId).name("Customer").build();
        BeerOrderLine existingLine = BeerOrderLine.builder().id(lineId).build();
        BeerOrder beerOrder = BeerOrder.builder()
            .id(orderId)
            .customer(customer)
            .beerOrderLines(new HashSet<>(Set.of(existingLine)))
            .build();
        BeerOrderUpdateDTO updateDTO = BeerOrderUpdateDTO.builder()
            .customerId(customerId)
            .beerOrderLines(Set.of(BeerOrderLineUpdateDTO.builder().id(lineId).beerId(beerId).orderQuantity(1).build()))
            .build();
        given(beerOrderRepository.findById(orderId)).willReturn(Optional.of(beerOrder));
        given(customerRepository.findById(customerId)).willReturn(Optional.of(customer));
        given(beerRepository.findById(beerId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> beerOrderService.editBeerOrder(orderId, updateDTO))
            .isInstanceOf(NotFoundException.class);
    }

    @Test
    void patchBeerOrderReturnsEmpty() {
        assertThat(beerOrderService.patchBeerOrder(UUID.randomUUID(), BeerOrderDTO.builder().build())).isEmpty();
    }

}
