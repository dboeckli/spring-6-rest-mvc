package ch.dboeckli.spring.restmvc.rest.controller;

import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.ComposeContainer;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import ch.dboeckli.spring.restmvc.test.config.ComposeTestSupport;
import ch.dboeckli.spring.restmvc.entity.Beer;
import ch.dboeckli.spring.restmvc.event.events.BeerCreatedEvent;
import ch.dboeckli.spring.restmvc.event.events.BeerDeleteEvent;
import ch.dboeckli.spring.restmvc.event.events.BeerPatchEvent;
import ch.dboeckli.spring.restmvc.mapper.BeerMapper;
import ch.dboeckli.spring.restmvc.repository.BeerOrderLinesRepository;
import ch.dboeckli.spring.restmvc.repository.BeerRepository;
import ch.guru.springframework.spring6restmvcapi.dto.BeerDTO;
import ch.guru.springframework.spring6restmvcapi.dto.BeerStyle;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

import static ch.dboeckli.spring.restmvc.service.BeerServiceJpaImpl.MAX_PAGE_SIZE;
import static org.hamcrest.core.Is.is;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
class BeerControllerIT {

    @Container
    static final ComposeContainer COMPOSE_CONTAINER = ComposeTestSupport.composeContainer(BeerControllerIT.class)
        .withServices(ComposeTestSupport.KAFKA_SERVICE, ComposeTestSupport.AUTH_SERVER_SERVICE)
        .withExposedService(ComposeTestSupport.KAFKA_SERVICE, ComposeTestSupport.KAFKA_PORT, Wait.forHealthcheck())
        .withExposedService(ComposeTestSupport.AUTH_SERVER_SERVICE, ComposeTestSupport.AUTH_SERVER_PORT,
                Wait.forHttp("/actuator/health/readiness").forPort(ComposeTestSupport.AUTH_SERVER_PORT));

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        ComposeTestSupport.registerProperties(registry, COMPOSE_CONTAINER);
    }

    public static final SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor jwtRequestPostProcessor = jwt()
        .jwt(jwt -> jwt.claims(claims -> {
            claims.put("scope", "message.read");
            claims.put("scope", "message.write");
        }).subject("messaging-client").notBefore(Instant.now().minusSeconds(5L)));

    @Autowired
    ApplicationEvents applicationEvents;

    @Autowired
    BeerController beerController;

    @Autowired
    BeerRepository beerRepository;

    @Autowired
    BeerOrderLinesRepository beerOrderLinesRepository;

    @Autowired
    BeerMapper beerMapper;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    WebApplicationContext webApplicationContext;

    @Autowired
    private CacheManager cacheManager;

    @Value("${spring.security.user.name}")
    private String username;

    @Value("${spring.security.user.password}")
    private String password;

    @Value("${controllers.beer-controller.request-path}")
    private String requestPath;

    @Test
    @Transactional
    @Rollback(true)
    // we roll back to deletion to assure that the other tests are not failing
    void testDeleteBeerById() {
        Beer beer = beerRepository.findAll().getFirst();
        beerController.deleteBeer(beer.getId());

        assertFalse(beerRepository.findById(beer.getId()).isPresent());
    }

    @Test
    @Transactional
    @Rollback(true)
    // we roll back to deletion to assure that the other tests are not failing
    void testDeleteBeerByIdNotFound() {
        UUID missingBeerId = UUID.randomUUID();

        assertThrows(NotFoundException.class, () -> beerController.deleteBeer(missingBeerId));
    }

    @Test
    @Transactional
    @Rollback(true)
    // we rollback to deletion to assuere that the other tests are not failling
    void testSaveBeer() {
        BeerDTO newBeerDTO = BeerDTO.builder()
            .beerName("verynewBeer")
            .beerStyle(BeerStyle.GOSE)
            .upc("upc")
            .price(BigDecimal.valueOf(55))
            .quantityOnHand(2)
            .build();

        BeerDTO createdBeer = beerController.createBeer(newBeerDTO).getBody();
        assertAll(() -> {
            assertNotNull(createdBeer);
            assertEquals("verynewBeer", createdBeer.getBeerName());
            assertNotNull(beerController.getBeerById(createdBeer.getId()));
        });
    }

    @Test
    void testSaveBeerWithMockMVC() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();

        BeerDTO newBeerDTO = BeerDTO.builder()
            .beerName("verynewBeer")
            .beerStyle(BeerStyle.GOSE)
            .upc("upc")
            .price(BigDecimal.valueOf(55))
            .quantityOnHand(2)
            .build();

        MvcResult result = mockMvc
            .perform(post(requestPath + "/createBeer").with(jwtRequestPostProcessor)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(newBeerDTO)))
            .andExpect(status().isCreated())
            .andReturn();

        String jsonResponse = result.getResponse().getContentAsString();
        BeerDTO beerDTO = objectMapper.readValue(jsonResponse, new TypeReference<>() {
        });

        assertAll(() -> {
            assertNotNull(beerDTO);
            assertEquals("verynewBeer", beerDTO.getBeerName());
            assertEquals(1, applicationEvents.stream(BeerCreatedEvent.class).count());
            assertEquals("verynewBeer",
                    applicationEvents.stream(BeerCreatedEvent.class).findFirst().get().getBeer().getBeerName());
            assertEquals("messaging-client",
                    applicationEvents.stream(BeerCreatedEvent.class).findFirst().get().getAuthentication().getName());
        });
    }

    @Test
    @Transactional
    @Rollback(true)
    // we roll back to deletion to assure that the other tests are not failing
    void testUpdateExistingBeer() {
        Beer beer = beerRepository.findAll().getFirst();
        BeerDTO beerDTO = beerMapper.beerToBeerDto(beer);

        beerDTO.setBeerName("UPDATED BEER");
        beerDTO.setId(null);
        beerDTO.setVersion(null);

        BeerDTO editedBeer = beerController.editBeer(beerDTO, beer.getId()).getBody();
        assertAll(() -> {
            assertNotNull(editedBeer);
            assertEquals("UPDATED BEER", editedBeer.getBeerName());
        });
    }

    @Test
    void testUpdateBeerWithMockMVC() throws Exception {
        Beer beerToUpdate = beerRepository.findAll().getFirst();
        BeerDTO beerToUpdateDTO = beerMapper.beerToBeerDto(beerToUpdate);
        beerToUpdateDTO.setBeerName("UPDATED BEER");

        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();

        MvcResult result = mockMvc
            .perform(put(requestPath + "/editBeer/{beerId}", beerToUpdate.getId()).with(jwtRequestPostProcessor)
                .accept(MediaType.APPLICATION_JSON)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(beerToUpdateDTO)))
            .andExpect(status().isOk())
            .andReturn();

        String jsonResponse = result.getResponse().getContentAsString();
        BeerDTO beerDTO = objectMapper.readValue(jsonResponse, new TypeReference<>() {
        });

        assertAll(() -> {
            assertNotNull(beerDTO);
            assertEquals("UPDATED BEER", beerDTO.getBeerName());
            assertEquals(1, applicationEvents.stream(BeerCreatedEvent.class).count());
            assertEquals("UPDATED BEER",
                    applicationEvents.stream(BeerCreatedEvent.class).findFirst().get().getBeer().getBeerName());
            assertEquals("messaging-client",
                    applicationEvents.stream(BeerCreatedEvent.class).findFirst().get().getAuthentication().getName());
        });
    }

    @Test
    @Transactional
    @Rollback(true)
    // we roll back to deletion to assure that the other tests are not failing
    void testUpdateExistingBeerButNotFound() {
        BeerDTO missingBeer = BeerDTO.builder().build();
        UUID missingBeerId = UUID.randomUUID();

        assertThrows(NotFoundException.class, () -> beerController.editBeer(missingBeer, missingBeerId));
    }

    @Test
    @Transactional
    @Rollback(true)
    // we roll back to deletion to assure that the other tests are not failing
    void testPatchBeer() {
        Beer givenBeer = beerRepository.findAll().getFirst();
        BeerDTO beerDTO = beerMapper.beerToBeerDto(givenBeer);
        beerDTO.setBeerName("Well");

        BeerDTO editedBeerDTO = beerController.patchBeer(beerDTO, beerDTO.getId()).getBody();

        assertAll(() -> {
            assertNotNull(editedBeerDTO);
            assertEquals("Well", editedBeerDTO.getBeerName());
        });
    }

    @Test
    @Transactional
    @Rollback(true)
    // we roll back to deletion to assure that the other tests are not failing
    void testPatchBeerDoesNotExist() {
        BeerDTO beerDTO = BeerDTO.builder().build();
        UUID missingBeerId = UUID.randomUUID();

        assertThrows(NotFoundException.class, () -> beerController.patchBeer(beerDTO, missingBeerId));
    }

    @Test
    void testPatchBeerWithMockMVC() throws Exception {
        Beer beerToUpdate = beerRepository.findAll().getFirst();
        BeerDTO beerToUpdateDTO = beerMapper.beerToBeerDto(beerToUpdate);
        beerToUpdateDTO.setBeerName("PATCHED BEER");

        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();

        MvcResult result = mockMvc
            .perform(patch(requestPath + "/patchBeer/{beerId}", beerToUpdate.getId()).with(jwtRequestPostProcessor)
                .accept(MediaType.APPLICATION_JSON)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(beerToUpdateDTO)))
            .andExpect(status().isOk())
            .andReturn();

        String jsonResponse = result.getResponse().getContentAsString();
        BeerDTO beerDTO = objectMapper.readValue(jsonResponse, new TypeReference<>() {
        });

        assertAll(() -> {
            assertNotNull(beerDTO);
            assertEquals("PATCHED BEER", beerDTO.getBeerName());
            assertEquals(1, applicationEvents.stream(BeerPatchEvent.class).count());
            assertEquals("PATCHED BEER",
                    applicationEvents.stream(BeerPatchEvent.class).findFirst().get().getBeer().getBeerName());
            assertEquals("messaging-client",
                    applicationEvents.stream(BeerPatchEvent.class).findFirst().get().getAuthentication().getName());
        });
    }

    @Test
    void testListBeers() {
        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController.listBeers(null, null,
                null, null, null);
        Page<@NonNull BeerDTO> beersDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beersDtos);
            assertEquals(503, beersDtos.getTotalElements());
            assertEquals(21, beersDtos.getTotalPages());
            assertEquals(25, beersDtos.getNumberOfElements());
            assertEquals(0, beersDtos.getNumber());
        });
    }

    @Test
    void testListBeersWithMaxPageSize() {
        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController.listBeers(null, null,
                null, null, MAX_PAGE_SIZE + 1);
        Page<@NonNull BeerDTO> beersDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beersDtos);
            assertEquals(503, beersDtos.getTotalElements());
            assertEquals(6, beersDtos.getTotalPages());
            assertEquals(MAX_PAGE_SIZE, beersDtos.getNumberOfElements());
            assertEquals(0, beersDtos.getNumber());
        });
    }

    @Test
    void testListBeerByName() {
        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController.listBeers("IPA", null,
                null, null, null);
        Page<@NonNull BeerDTO> beersDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beersDtos);
            assertEquals(60, beersDtos.getTotalElements());
        });
    }

    @Test
    void testListBeersByName() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();

        mockMvc.perform(get(requestPath + "/listBeers")
            // .with(httpBasic(username, password))
            .with(jwtRequestPostProcessor)
            .queryParam("beerName", "IPA")
            .queryParam("pageSize", "800")).andExpect(status().isOk()).andExpect(jsonPath("$.content.size()", is(60)));
    }

    @Test
    void testListBeersByNameWithWrongCredentials() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();

        mockMvc
            .perform(get(requestPath + "/listBeers").with(httpBasic("wrongwusername", "wrongpassword"))
                .queryParam("beerName", "IPA")
                .queryParam("pageSize", "800"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void testListBeerByNamePage2() {
        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController.listBeers("IPA", null,
                null, 2, 50);
        Page<@NonNull BeerDTO> beersDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beersDtos);
            assertEquals(60, beersDtos.getTotalElements());
            assertEquals(1, beersDtos.getNumber());
            assertEquals(2, beersDtos.getTotalPages());
            assertEquals(10, beersDtos.getNumberOfElements());
        });
    }

    @Test
    void testListBeerByStyleAndBeerName() {
        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController.listBeers("IPA",
                BeerStyle.IPA, null, null, null);
        Page<@NonNull BeerDTO> beersDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beersDtos);
            assertEquals(57, beersDtos.getTotalElements());
        });
    }

    @Test
    void testListBeerNameWithShowInventory() {
        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController
            .listBeers("Ninja Porter", null, true, null, null);
        Page<@NonNull BeerDTO> beersDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beersDtos);
            assertEquals(1, beersDtos.getTotalElements());
            assertEquals("Ninja Porter", beersDtos.getContent().getFirst().getBeerName());
            assertEquals(140, beersDtos.getContent().getFirst().getQuantityOnHand());
        });
    }

    @Test
    void testListBeerNameWithoutShowInventory() {
        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController
            .listBeers("Ninja Porter", null, false, null, null);
        Page<@NonNull BeerDTO> beersDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beersDtos);
            assertEquals(1, beersDtos.getTotalElements());
            assertEquals("Ninja Porter", beersDtos.getContent().getFirst().getBeerName());
            assertNull(beersDtos.getContent().getFirst().getQuantityOnHand());
        });
    }

    @Test
    void testListBeerNameWithNullShowInventory() {
        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController
            .listBeers("Ninja Porter", null, null, null, null);
        Page<@NonNull BeerDTO> beersDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beersDtos);
            assertEquals(1, beersDtos.getTotalElements());
            assertEquals("Ninja Porter", beersDtos.getContent().getFirst().getBeerName());
            assertNull(beersDtos.getContent().getFirst().getQuantityOnHand());
        });
    }

    @Test
    void testListBeerByStyle() {
        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController.listBeers(null,
                BeerStyle.IPA, null, null, null);
        Page<@NonNull BeerDTO> beersDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beersDtos);
            assertEquals(110, beersDtos.getTotalElements());
        });
    }

    @Test
    @Transactional
    @Rollback(true)
    // we roll back to deletion to assure that the other tests are not failing
    void testEmptyListBeer() {
        beerOrderLinesRepository.deleteAll();
        beerRepository.deleteAll();

        // we need to clear the cache, because the deleteAll (in the repository class)
        // does not evict the cache
        Collection<String> cacheNames = cacheManager.getCacheNames();
        cacheNames.forEach(cacheName -> cacheManager.getCache(cacheName).clear());

        ResponseEntity<@NonNull Page<@NonNull BeerDTO>> beersDtoResponseEntity = beerController.listBeers(null, null,
                null, null, null);
        Page<@NonNull BeerDTO> beerDtos = beersDtoResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beerDtos);
            assertEquals(0, beerDtos.getTotalElements());
        });
    }

    @Test
    @Transactional
    @Rollback(true)
    // we roll back to deletion to assure that the other tests are not failing
    void testDeleteBeerWithMockMVC() throws Exception {
        Beer beerToDelete = beerRepository.findAll().getFirst();

        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();

        mockMvc
            .perform(delete(requestPath + "/deleteBeer/{beerId}", beerToDelete.getId()).with(jwtRequestPostProcessor)
                .accept(MediaType.APPLICATION_JSON)
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk());

        assertAll(() -> {
            assertEquals(1, applicationEvents.stream(BeerDeleteEvent.class).count());
            BeerDeleteEvent deleteEvent = applicationEvents.stream(BeerDeleteEvent.class).findFirst().orElseThrow();
            assertEquals(beerToDelete.getId(), deleteEvent.getBeer().getId());
            assertEquals(beerToDelete.getBeerName(), deleteEvent.getBeer().getBeerName());
            assertEquals("messaging-client", deleteEvent.getAuthentication().getName());
        });
    }

    @Test
    void testGetBeerById() {
        UUID givenBeerId = beerRepository.findAll().getFirst().getId();

        ResponseEntity<@NonNull BeerDTO> beerDTOResponseEntity = beerController.getBeerById(givenBeerId);
        BeerDTO beerDTO = beerDTOResponseEntity.getBody();

        assertAll(() -> {
            assertNotNull(beerDTO);
            assertEquals(givenBeerId, beerDTO.getId());
        });
    }

    @Test
    void testGetBeerByIdNotFound() {
        UUID missingBeerId = UUID.randomUUID();

        assertThrows(NotFoundException.class, () -> beerController.getBeerById(missingBeerId));
    }

}
