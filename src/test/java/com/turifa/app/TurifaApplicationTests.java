package com.turifa.app;

import org.junit.jupiter.api.Test;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.turifa.app.model.Role;
import com.turifa.app.model.User;
import com.turifa.app.model.Buyer;
import com.turifa.app.model.Order;
import com.turifa.app.model.OrderTicket;
import com.turifa.app.model.Payment;
import com.turifa.app.model.PaymentEvent;
import com.turifa.app.model.Raffle;
import com.turifa.app.model.Ticket;
import com.turifa.app.security.AuthenticatedUser;
import com.turifa.app.repository.BuyerRepository;
import com.turifa.app.repository.OrderRepository;
import com.turifa.app.repository.OrderTicketRepository;
import com.turifa.app.repository.PaymentEventRepository;
import com.turifa.app.repository.PaymentRepository;
import com.turifa.app.repository.RaffleRepository;
import com.turifa.app.repository.RoleRepository;
import com.turifa.app.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import com.turifa.app.dto.RaffleAdminRequest;
import com.turifa.app.dto.RaffleAdminResponse;
import com.turifa.app.dto.ReservationResponse;
import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.OrderStatus;
import com.turifa.app.enums.SalesChannel;
import com.turifa.app.enums.TicketStatus;
import com.turifa.app.service.AdminRaffleService;
import com.turifa.app.service.PurchaseReceiptNotificationService;
import com.turifa.app.service.WompiTransactionClient;
import com.turifa.app.service.WompiTransactionSnapshot;
import com.turifa.app.service.WompiWebhookService;
import com.turifa.app.repository.TicketRepository;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class TurifaApplicationTests {

	@Autowired
	private AdminRaffleService adminRaffleService;

	@Autowired
	private TicketRepository ticketRepository;

	@Autowired
	private BuyerRepository buyerRepository;

	@Autowired
	private RaffleRepository raffleRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private RoleRepository roleRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private OrderTicketRepository orderTicketRepository;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private PaymentEventRepository paymentEventRepository;

	@Autowired
	private PurchaseReceiptNotificationService receiptNotificationService;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private Clock clock;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
	}

	@Test
	void publicHomePageIsAvailableWithoutAuthentication() throws Exception {
		mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andExpect(forwardedUrl("index.html"));
		mockMvc.perform(get("/index.html"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
		mockMvc.perform(get("/terminos.html"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
		mockMvc.perform(get("/images/premio-mayor-byd-yuan-plus.jpg"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_JPEG));
	}

	@Test
	@Transactional
	void adminRaffleCreationAndRangeUpdateMaintainTicketInventory() {
		RaffleAdminResponse created = adminRaffleService.createRaffle(
				request(1000, 1002), null);
		assertEquals(3L, ticketRepository.countByRaffle_IdAndStatus(
				created.id(), TicketStatus.AVAILABLE));

		adminRaffleService.updateRaffle(created.id(), request(2000, 2001));

		var tickets = ticketRepository.findAllByRaffle_IdAndStatusOrderByTicketNumber(
				created.id(), TicketStatus.AVAILABLE, PageRequest.of(0, 10));
		assertEquals(2, tickets.getTotalElements());
		assertEquals(java.util.List.of(2000, 2001),
				tickets.getContent().stream().map(ticket -> ticket.getTicketNumber()).toList());
	}

	@Test
	@Transactional
	void adminCanFilterRafflesBySellerWithRegisteredSales() throws Exception {
		Role sellerRole = roleRepository.findByRoleCode("SELLER")
				.orElseGet(() -> {
					Role role = new Role();
					role.setRoleCode("SELLER");
					role.setDescription("Vendedor de boletas.");
					return roleRepository.saveAndFlush(role);
				});
		User seller = new User();
		seller.setFullName("Vendedor filtro");
		seller.setEmail("seller-" + UUID.randomUUID() + "@example.test");
		seller.setPasswordHash("test-password-hash");
		seller.setStatus("ACTIVE");
		seller.setRoles(java.util.Set.of(sellerRole));
		seller = userRepository.saveAndFlush(seller);

		RaffleAdminResponse firstRaffle = adminRaffleService.createRaffle(request(6100, 6101), null);
		RaffleAdminResponse secondRaffle = adminRaffleService.createRaffle(request(6200, 6201), null);
		adminRaffleService.createRaffle(request(6300, 6301), null);
		recordSellerOrder(firstRaffle, seller);
		recordSellerOrder(secondRaffle, seller);

		Role adminRole = new Role();
		adminRole.setRoleCode("ADMIN");
		User admin = new User();
		admin.setEmail("admin-seller-filter@example.test");
		admin.setFullName("Test Admin");
		admin.setStatus("ACTIVE");
		admin.setRoles(java.util.Set.of(adminRole));
		AuthenticatedUser principal = new AuthenticatedUser(admin);

		mockMvc.perform(get("/api/admin/sellers").with(user(principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].id").value(hasItem(seller.getId().intValue())))
				.andExpect(jsonPath("$[*].fullName").value(hasItem("Vendedor filtro")));

		mockMvc.perform(get("/api/admin/raffles")
				.param("sellerId", seller.getId().toString())
				.with(user(principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[*].id").value(containsInAnyOrder(
						firstRaffle.id().intValue(), secondRaffle.id().intValue())));
	}

	@Test
	@Transactional
	void adminCanCreateSellerAccount() throws Exception {
		Role adminRole = roleRepository.findByRoleCode("ADMIN")
				.orElseGet(() -> {
					Role role = new Role();
					role.setRoleCode("ADMIN");
					role.setDescription("Administrador del sistema.");
					return roleRepository.saveAndFlush(role);
				});
		User admin = new User();
		admin.setFullName("Administrador de prueba");
		admin.setEmail("seller-admin-" + UUID.randomUUID() + "@example.test");
		admin.setPasswordHash("test-password-hash");
		admin.setStatus("ACTIVE");
		admin.setRoles(java.util.Set.of(adminRole));
		AuthenticatedUser principal = new AuthenticatedUser(admin);
		String sellerEmail = "new-seller-" + UUID.randomUUID() + "@example.test";

		mockMvc.perform(post("/api/admin/sellers")
				.with(user(principal))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "fullName": "Vendedor de prueba",
						  "email": "%s",
						  "phone": "3001234567",
						  "password": "secure-password-123"
						}
						""".formatted(sellerEmail)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.fullName").value("Vendedor de prueba"));

		User seller = userRepository.findByEmailIgnoreCase(sellerEmail).orElseThrow();
		assertEquals("ACTIVE", seller.getStatus());
		assertEquals("SELLER", seller.getRoles().iterator().next().getRoleCode());
	}

	@Test
	@Transactional
	void adminCommissionSummaryUsesEachRafflesRateAndOnlyPaidSellerOrders() throws Exception {
		Role sellerRole = roleRepository.findByRoleCode("SELLER")
				.orElseGet(() -> {
					Role role = new Role();
					role.setRoleCode("SELLER");
					role.setDescription("Vendedor de boletas.");
					return roleRepository.saveAndFlush(role);
				});
		User seller = new User();
		seller.setFullName("Vendedor comisiones");
		seller.setEmail("seller-commission-" + UUID.randomUUID() + "@example.test");
		seller.setPasswordHash("test-password-hash");
		seller.setStatus("ACTIVE");
		seller.setRoles(java.util.Set.of(sellerRole));
		seller = userRepository.saveAndFlush(seller);

		Raffle raffleAtFivePercent = raffleRepository.findById(
				adminRaffleService.createRaffle(request(6700, 6701), null).id()).orElseThrow();
		Raffle raffleAtSevenPercent = raffleRepository.findById(
				adminRaffleService.createRaffle(request(6702, 6703, new BigDecimal("7.00")), null).id())
				.orElseThrow();
		recordCommissionOrder(raffleAtFivePercent, seller, SalesChannel.SELLER, OrderStatus.PAID, "100.00");
		recordCommissionOrder(raffleAtFivePercent, seller, SalesChannel.SELLER, OrderStatus.PAID, "100.00");
		recordCommissionOrder(raffleAtSevenPercent, seller, SalesChannel.SELLER, OrderStatus.PAID, "100.00");
		recordCommissionOrder(raffleAtFivePercent, seller, SalesChannel.SELLER, OrderStatus.RESERVED, "100.00");
		recordCommissionOrder(raffleAtFivePercent, seller, SalesChannel.SELLER, OrderStatus.REFUNDED, "100.00");
		recordCommissionOrder(raffleAtFivePercent, null, SalesChannel.DIRECT, OrderStatus.PAID, "100.00");

		Role adminRole = roleRepository.findByRoleCode("ADMIN")
				.orElseGet(() -> {
					Role role = new Role();
					role.setRoleCode("ADMIN");
					role.setDescription("Administrador del sistema.");
					return roleRepository.saveAndFlush(role);
				});
		User admin = new User();
		admin.setFullName("Administrador comisiones");
		admin.setEmail("admin-commission-" + UUID.randomUUID() + "@example.test");
		admin.setPasswordHash("test-password-hash");
		admin.setStatus("ACTIVE");
		admin.setRoles(java.util.Set.of(adminRole));

		mockMvc.perform(get("/api/admin/commissions")
				.with(user(new AuthenticatedUser(admin))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.sellerId == " + seller.getId() + ")]", hasSize(1)))
				.andExpect(jsonPath("$[?(@.sellerId == " + seller.getId() + ")].sellerName")
						.value(hasItem("Vendedor comisiones")))
				.andExpect(jsonPath("$[?(@.sellerId == " + seller.getId() + ")].paidOrders").value(hasItem(3)))
				.andExpect(jsonPath("$[?(@.sellerId == " + seller.getId() + ")].paidSales").value(hasItem(300.00)))
				.andExpect(jsonPath("$[?(@.sellerId == " + seller.getId() + ")].commissionAmount")
						.value(hasItem(17.00)));
		mockMvc.perform(get("/api/admin/commissions")
				.with(user(new AuthenticatedUser(seller))))
				.andExpect(status().isForbidden());
	}

	@Test
	@Transactional
	void sellerReservationIsAttributedToTheirAccountAndOnlyTheyCanReadSellerOrders() throws Exception {
		Role sellerRole = roleRepository.findByRoleCode("SELLER")
				.orElseGet(() -> {
					Role role = new Role();
					role.setRoleCode("SELLER");
					role.setDescription("Vendedor de boletas.");
					return roleRepository.saveAndFlush(role);
				});
		User seller = new User();
		seller.setFullName("Vendedor autenticado");
		seller.setEmail("seller-reservation-" + UUID.randomUUID() + "@example.test");
		seller.setPasswordHash("test-password-hash");
		seller.setStatus("ACTIVE");
		seller.setRoles(java.util.Set.of(sellerRole));
		seller = userRepository.saveAndFlush(seller);
		AuthenticatedUser principal = new AuthenticatedUser(seller);

		RaffleAdminResponse raffleResponse = adminRaffleService.createRaffle(
				request(6400, 6401), null);
		Raffle raffle = raffleRepository.findById(raffleResponse.id()).orElseThrow();
		raffle.setStatus(RaffleStatus.ACTIVE);
		raffleRepository.saveAndFlush(raffle);

		String response = mockMvc.perform(post("/api/raffles/{raffleId}/reservations", raffle.getId())
				.with(user(principal))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "buyer": {
						    "fullName": "Comprador del vendedor",
						    "phone": "3001234567",
						    "email": "buyer@example.test",
						    "documentType": null,
						    "documentNumber": null
						  },
						  "ticketNumbers": [6400]
						}
						"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ticketNumbers[0]").value(6400))
				.andReturn()
				.getResponse()
				.getContentAsString();
		String orderCode = objectMapper.readValue(response, ReservationResponse.class).orderCode();
		Order order = orderRepository.findByOrderCode(orderCode).orElseThrow();
		assertEquals(SalesChannel.SELLER, order.getSalesChannel());
		assertEquals(seller.getId(), order.getSellerUserId());

		mockMvc.perform(get("/api/seller/orders").with(user(principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[*].buyerFullName")
						.value(hasItem("Comprador del vendedor")));
		mockMvc.perform(get("/api/admin/orders").with(user(principal)))
				.andExpect(status().isForbidden());
	}

	@Test
	@Transactional
	void clientCanFilterOnlyTheirRafflesBySellersWithSales() throws Exception {
		Role sellerRole = roleRepository.findByRoleCode("SELLER")
				.orElseGet(() -> {
					Role role = new Role();
					role.setRoleCode("SELLER");
					role.setDescription("Vendedor de boletas.");
					return roleRepository.saveAndFlush(role);
				});
		User seller = new User();
		seller.setFullName("Vendedor cliente");
		seller.setEmail("seller-client-" + UUID.randomUUID() + "@example.test");
		seller.setPasswordHash("test-password-hash");
		seller.setStatus("ACTIVE");
		seller.setRoles(java.util.Set.of(sellerRole));
		seller = userRepository.saveAndFlush(seller);

		Role clientRole = roleRepository.findByRoleCode("CLIENT")
				.orElseGet(() -> {
					Role role = new Role();
					role.setRoleCode("CLIENT");
					role.setDescription("Cliente que administra sus sorteos.");
					return roleRepository.saveAndFlush(role);
				});
		User owner = new User();
		owner.setFullName("Cliente filtro");
		owner.setEmail("client-filter-" + UUID.randomUUID() + "@example.test");
		owner.setPasswordHash("test-password-hash");
		owner.setStatus("ACTIVE");
		owner.setRoles(java.util.Set.of(clientRole));
		owner = userRepository.saveAndFlush(owner);
		User otherOwner = new User();
		otherOwner.setFullName("Otro cliente");
		otherOwner.setEmail("other-client-" + UUID.randomUUID() + "@example.test");
		otherOwner.setPasswordHash("test-password-hash");
		otherOwner.setStatus("ACTIVE");
		otherOwner.setRoles(java.util.Set.of(clientRole));
		otherOwner = userRepository.saveAndFlush(otherOwner);

		RaffleAdminResponse ownedRaffle = adminRaffleService.createOwnedRaffle(
				request(6400, 6401), owner.getId());
		adminRaffleService.createOwnedRaffle(request(6500, 6501), owner.getId());
		RaffleAdminResponse otherOwnersRaffle = adminRaffleService.createOwnedRaffle(
				request(6600, 6601), otherOwner.getId());
		recordSellerOrder(ownedRaffle, seller);
		recordSellerOrder(otherOwnersRaffle, seller);

		AuthenticatedUser principal = new AuthenticatedUser(owner);
		mockMvc.perform(get("/api/client/sellers").with(user(principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].id").value(hasItem(seller.getId().intValue())));

		mockMvc.perform(get("/api/client/raffles")
				.param("sellerId", seller.getId().toString())
				.with(user(principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].id").value(ownedRaffle.id().intValue()));
	}

	@Test
	@Transactional
	void publicAndAdminRaffleViewsIdentifyTheOwnerWithoutPublishingTheirEmail() throws Exception {
		User owner = new User();
		owner.setFullName("Propietario de prueba");
		owner.setEmail("owner-" + UUID.randomUUID() + "@example.test");
		owner.setPasswordHash("test-password-hash");
		owner.setStatus("ACTIVE");
		owner = userRepository.saveAndFlush(owner);

		RaffleAdminRequest activeRequest = new RaffleAdminRequest(
				"Sorteo con propietario",
				null,
				1500,
				1501,
				new BigDecimal("25.00"),
				2,
				1,
				15,
				new BigDecimal("5.00"),
				"COP",
				null,
				null,
				null,
				RaffleStatus.ACTIVE,
				"/images/premio-mayor-byd-yuan-plus.jpg",
				null);
		RaffleAdminResponse created = adminRaffleService.createRaffle(activeRequest, owner.getId());

		mockMvc.perform(get("/api/raffles"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].ownerFullName").value(hasItem("Propietario de prueba")));
		mockMvc.perform(get("/api/raffles/{raffleId}", created.id()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ownerFullName").value("Propietario de prueba"))
				.andExpect(jsonPath("$.prizeImageUrl")
						.value("/images/premio-mayor-byd-yuan-plus.jpg"))
				.andExpect(jsonPath("$.ownerEmail").doesNotExist());

		Role role = new Role();
		role.setRoleCode("ADMIN");
		User admin = new User();
		admin.setEmail("admin-raffle-owner@example.test");
		admin.setFullName("Test Admin");
		admin.setStatus("ACTIVE");
		admin.setRoles(java.util.Set.of(role));
		AuthenticatedUser principal = new AuthenticatedUser(admin);

		mockMvc.perform(get("/api/admin/raffles").with(user(principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].ownerFullName").value(hasItem("Propietario de prueba")))
				.andExpect(jsonPath("$[*].ownerEmail").value(hasItem(owner.getEmail())));
	}

	@Test
	@Transactional
	void adminOrderListShowsBuyerAndReservedTicketDetailsOnlyToAdmins() throws Exception {
		RaffleAdminResponse createdRaffle = adminRaffleService.createRaffle(
				request(5000, 5001), null);
		Raffle raffle = raffleRepository.findById(createdRaffle.id()).orElseThrow();

		Buyer buyer = new Buyer();
		buyer.setFullName("Reserva de prueba");
		buyer.setPhone("3001234567");
		buyer.setEmail("cliente@example.test");
		buyer = buyerRepository.saveAndFlush(buyer);

		Order order = new Order();
		order.setRaffle(raffle);
		order.setBuyer(buyer);
		order.setOrderCode(UUID.randomUUID().toString().replace("-", ""));
		order.setSalesChannel(SalesChannel.DIRECT);
		order.setStatus(OrderStatus.RESERVED);
		order.setSubtotal(new BigDecimal("25.00"));
		order.setTotalAmount(new BigDecimal("25.00"));
		order.setReservationExpiresAt(OffsetDateTime.now(clock).plusMinutes(15));
		order = orderRepository.saveAndFlush(order);

		Ticket ticket = ticketRepository.findAllByRaffle_IdAndStatusOrderByTicketNumber(
				raffle.getId(), TicketStatus.AVAILABLE, PageRequest.of(0, 1))
				.getContent()
				.get(0);
		ticket.setStatus(TicketStatus.RESERVED);
		OrderTicket assignment = new OrderTicket();
		assignment.setOrder(order);
		assignment.setTicket(ticket);
		orderTicketRepository.saveAndFlush(assignment);

		Role role = new Role();
		role.setRoleCode("ADMIN");
		User admin = new User();
		admin.setEmail("admin-orders@example.test");
		admin.setFullName("Test Admin");
		admin.setStatus("ACTIVE");
		admin.setRoles(java.util.Set.of(role));
		AuthenticatedUser principal = new AuthenticatedUser(admin);

		mockMvc.perform(get("/api/admin/orders"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/admin/orders")
				.param("status", "RESERVED")
				.with(user(principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(greaterThanOrEqualTo(1)))
				.andExpect(jsonPath("$.content[*].orderCode").value(hasItem(order.getOrderCode())))
				.andExpect(jsonPath("$.content[*].raffleName").value(hasItem(raffle.getName())))
				.andExpect(jsonPath("$.content[*].buyerFullName").value(hasItem("Reserva de prueba")))
				.andExpect(jsonPath("$.content[*].buyerPhone").value(hasItem("3001234567")))
				.andExpect(jsonPath("$.content[*].buyerEmail").value(hasItem("cliente@example.test")))
				.andExpect(jsonPath("$.content[*].ticketNumbers").value(
						hasItem(java.util.List.of(ticket.getTicketNumber()))))
				.andExpect(jsonPath("$.content[*].status").value(hasItem("RESERVED")));
	}

	@Test
	@Transactional
	void adminRaffleEndpointsRequireAdminAndSupportLifecycleOperations() throws Exception {
		mockMvc.perform(get("/api/admin/raffles"))
				.andExpect(status().isUnauthorized());

		User admin = new User();
		admin.setEmail("admin@example.test");
		admin.setFullName("Test Admin");
		admin.setStatus("ACTIVE");
		Role role = new Role();
		role.setRoleCode("ADMIN");
		admin.setRoles(java.util.Set.of(role));
		AuthenticatedUser principal = new AuthenticatedUser(admin);

		var createResult = mockMvc.perform(post("/api/admin/raffles")
				.with(user(principal))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(3000, 3001)))
				.andExpect(status().isCreated())
				.andReturn();
		String location = createResult.getResponse().getHeader("Location");
		long raffleId = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));

		mockMvc.perform(get("/api/admin/raffles").with(user(principal)))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/admin/raffles/{raffleId}", raffleId)
				.with(user(principal)))
				.andExpect(status().isOk());

		mockMvc.perform(put("/api/admin/raffles/{raffleId}", raffleId)
				.with(user(principal))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestJson(3000, 3001)))
				.andExpect(status().isOk());

		mockMvc.perform(delete("/api/admin/raffles/{raffleId}", raffleId)
				.with(user(principal))
				.with(csrf()))
				.andExpect(status().isNoContent());
	}

	@Test
	void wompiWebhookRouteIsPublicAndExemptFromCsrf() throws Exception {
		mockMvc.perform(post("/api/webhooks/wompi")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void wompiCheckoutRouteIsPublic() throws Exception {
		mockMvc.perform(post("/api/payments/wompi/orders/missing-order/checkout")
				.with(csrf()))
				.andExpect(status().isNotFound());
	}

	@Test
	@Transactional
	void signedWompiApprovalPersistsEventPaymentAndSellsReservedTickets() throws Exception {
		RaffleAdminResponse createdRaffle = adminRaffleService.createRaffle(
				request(4000, 4001), null);
		Raffle raffle = raffleRepository.findById(createdRaffle.id()).orElseThrow();

		Buyer buyer = new Buyer();
		buyer.setFullName("Transactional Test");
		buyer.setPhone("3000000000");
		buyer = buyerRepository.saveAndFlush(buyer);

		String orderCode = UUID.randomUUID().toString().replace("-", "");
		Order order = new Order();
		order.setRaffle(raffle);
		order.setBuyer(buyer);
		order.setOrderCode(orderCode);
		order.setSalesChannel(SalesChannel.DIRECT);
		order.setStatus(OrderStatus.RESERVED);
		order.setSubtotal(new BigDecimal("25.00"));
		order.setTotalAmount(new BigDecimal("25.00"));
		order.setReservationExpiresAt(OffsetDateTime.now(clock).plusMinutes(15));
		order = orderRepository.saveAndFlush(order);

		Ticket ticket = ticketRepository.findAllByRaffle_IdAndStatusOrderByTicketNumber(
				raffle.getId(), TicketStatus.AVAILABLE, PageRequest.of(0, 1))
				.getContent()
				.get(0);
		ticket.setStatus(TicketStatus.RESERVED);
		OrderTicket assignment = new OrderTicket();
		assignment.setOrder(order);
		assignment.setTicket(ticket);
		assignment.setIsCurrent(true);
		orderTicketRepository.saveAndFlush(assignment);

		String secret = "transactional-test-secret";
		WompiTestEvent wompiTestEvent = wompiApproval(orderCode, 2500, secret);
		String transactionId = "wompi-" + orderCode;
		WompiTransactionClient transactionClient = mock(WompiTransactionClient.class);
		when(transactionClient.getTransaction(transactionId)).thenReturn(new WompiTransactionSnapshot(
				transactionId, orderCode, "APPROVED", BigInteger.valueOf(2500), "COP"));
		WompiWebhookService webhookService = new WompiWebhookService(
				paymentEventRepository,
				paymentRepository,
				orderRepository,
				orderTicketRepository,
				receiptNotificationService,
				transactionClient,
				objectMapper,
				clock,
				transactionManager,
				secret);

		webhookService.process(wompiTestEvent.payload(), wompiTestEvent.checksum());

		assertEquals(OrderStatus.PAID, order.getStatus());
		assertEquals(TicketStatus.SOLD, ticket.getStatus());
		Payment payment = paymentRepository
				.findByPaymentProviderAndProviderReference("WOMPI", transactionId)
				.orElseThrow();
		assertEquals("APPROVED", payment.getStatus());
		PaymentEvent paymentEvent = paymentEventRepository
				.findByPaymentProviderAndExternalEventId("WOMPI", wompiTestEvent.checksum())
				.orElseThrow();
		assertEquals("PROCESSED", paymentEvent.getProcessingStatus());
		assertNotNull(paymentEvent.getEventPayload());
	}

	private RaffleAdminRequest request(int start, int end) {
		return request(start, end, new BigDecimal("5.00"));
	}

	private RaffleAdminRequest request(int start, int end, BigDecimal commissionPercent) {
		return new RaffleAdminRequest(
				"Prueba transaccional",
				null,
				start,
				end,
				new BigDecimal("25.00"),
				2,
				1,
				15,
				commissionPercent,
				"COP",
				null,
				null,
				null,
				RaffleStatus.DRAFT,
				null,
				null);
	}

	private void recordCommissionOrder(
			Raffle raffle,
			User seller,
			SalesChannel salesChannel,
			OrderStatus status,
			String totalAmount) {
		Buyer buyer = new Buyer();
		buyer.setFullName("Comprador comisiones");
		buyer.setPhone("3001234567");
		buyer = buyerRepository.saveAndFlush(buyer);

		Order order = new Order();
		order.setRaffle(raffle);
		order.setBuyer(buyer);
		order.setSellerUserId(seller == null ? null : seller.getId());
		order.setOrderCode(UUID.randomUUID().toString().replace("-", ""));
		order.setSalesChannel(salesChannel);
		order.setStatus(status);
		order.setSubtotal(new BigDecimal(totalAmount));
		order.setTotalAmount(new BigDecimal(totalAmount));
		orderRepository.saveAndFlush(order);
	}

	private void recordSellerOrder(RaffleAdminResponse raffleResponse, User seller) {
		Raffle raffle = raffleRepository.findById(raffleResponse.id()).orElseThrow();
		Buyer buyer = new Buyer();
		buyer.setFullName("Comprador de prueba");
		buyer.setPhone("3001234567");
		buyer = buyerRepository.saveAndFlush(buyer);

		Order order = new Order();
		order.setRaffle(raffle);
		order.setBuyer(buyer);
		order.setSellerUserId(seller.getId());
		order.setOrderCode(UUID.randomUUID().toString().replace("-", ""));
		order.setSalesChannel(SalesChannel.SELLER);
		order.setStatus(OrderStatus.RESERVED);
		order.setSubtotal(new BigDecimal("25.00"));
		order.setTotalAmount(new BigDecimal("25.00"));
		order.setReservationExpiresAt(OffsetDateTime.now(clock).plusMinutes(15));
		orderRepository.saveAndFlush(order);
	}

	private String requestJson(int start, int end) {
		return """
				{
				  "name": "Prueba transaccional",
				  "description": null,
				  "ticketStartNumber": %d,
				  "ticketEndNumber": %d,
				  "ticketPrice": 25.00,
				  "maxTicketsPerOrder": 2,
				  "reservationMinutes": 15,
				  "sellerCommissionPercent": 5.00,
				  "currency": "COP",
				  "salesStartAt": null,
				  "salesEndAt": null,
				  "drawAt": null,
				  "status": "DRAFT"
				}
				""".formatted(start, end);
	}

	private WompiTestEvent wompiApproval(String orderCode, long amountInCents, String secret)
			throws NoSuchAlgorithmException {
		long timestamp = 1_798_000_000L;
		String transactionId = "wompi-" + orderCode;
		Map<String, Object> transaction = new LinkedHashMap<>();
		transaction.put("id", transactionId);
		transaction.put("reference", orderCode);
		transaction.put("status", "APPROVED");
		transaction.put("amount_in_cents", amountInCents);
		transaction.put("currency", "COP");
		Map<String, Object> data = Map.of("transaction", transaction);
		List<String> properties = List.of(
				"transaction.id", "transaction.status", "transaction.amount_in_cents");
		String signedText = transactionId + "APPROVED" + amountInCents + timestamp + secret;
		String checksum = HexFormat.of().withUpperCase().formatHex(
				MessageDigest.getInstance("SHA-256")
						.digest(signedText.getBytes(StandardCharsets.UTF_8)));
		Map<String, Object> signature = Map.of("properties", properties, "checksum", checksum);
		Map<String, Object> payload = Map.of(
				"event", "transaction.updated",
				"data", data,
				"signature", signature,
				"timestamp", timestamp);
		return new WompiTestEvent(payload, checksum);
	}

	private record WompiTestEvent(Map<String, Object> payload, String checksum) {
	}
}
