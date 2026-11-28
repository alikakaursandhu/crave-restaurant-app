package ca.tru.crave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ca.tru.crave.cart.CartService;
import ca.tru.crave.cart.CartService.AddItem;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.inventory.Ingredient;
import ca.tru.crave.inventory.IngredientRepository;
import ca.tru.crave.menu.MenuItem;
import ca.tru.crave.menu.MenuItemRepository;
import ca.tru.crave.order.OrderDtos.CheckoutRequest;
import ca.tru.crave.order.OrderDtos.OrderDto;
import ca.tru.crave.order.OrderDtos.StaffOrderLine;
import ca.tru.crave.order.OrderDtos.StaffOrderRequest;
import ca.tru.crave.order.OrderDtos.StatusChange;
import ca.tru.crave.order.FulfilmentType;
import ca.tru.crave.order.OrderRepository;
import ca.tru.crave.order.OrderService;
import ca.tru.crave.order.OrderStatus;
import ca.tru.crave.order.PaymentEnums.PaymentMethod;
import ca.tru.crave.order.SimulatedPaymentGateway.CardDetails;
import ca.tru.crave.reservation.ReservationDtos.ReservationRequest;
import ca.tru.crave.reservation.ReservationService;
import ca.tru.crave.staff.EmployeeService;
import ca.tru.crave.user.User;
import ca.tru.crave.user.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end checks of the most important requirements, running against the seeded demo data
 * in an in-memory H2 database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CraveIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired MenuItemRepository menuItems;
    @Autowired IngredientRepository ingredients;
    @Autowired OrderRepository orders;
    @Autowired CartService carts;
    @Autowired OrderService orderService;
    @Autowired ReservationService reservations;
    @Autowired EmployeeService employees;

    // ------------------------------------------------------------------ helpers

    private User user(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow();
    }

    private MenuItem item(String name) {
        return menuItems.findAll().stream().filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
    }

    private Ingredient ingredient(String name) {
        return ingredients.findAll().stream().filter(i -> i.getName().equals(name)).findFirst().orElseThrow();
    }

    private MockHttpSession login(String email, String password) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/auth/login").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SIGNED_IN"));
        return session;
    }

    private static CardDetails card(String number) {
        return new CardDetails(number, "12/30", "123", "Test Customer");
    }

    // ------------------------------------------------------------------ authentication & roles

    @Test
    void customerSignsInAndSeesOwnProfile() throws Exception {
        MockHttpSession s = login("emma@crave.test", "Customer@123");
        mvc.perform(get("/api/profile").session(s)).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("emma@crave.test"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void wrongPasswordGivesGenericMessage() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"emma@crave.test\",\"password\":\"nope12345\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Email or password invalid."));
    }

    @Test
    void protectedFeaturesNeedTheRightRole() throws Exception {
        mvc.perform(get("/api/cart")).andExpect(status().isUnauthorized());
        MockHttpSession customer = login("liam@crave.test", "Customer@123");
        mvc.perform(get("/api/manager/dashboard").session(customer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/kitchen/tickets").session(customer)).andExpect(status().isForbidden());
        MockHttpSession kitchen = login("kai@crave.test", "Staff@123");
        mvc.perform(get("/api/kitchen/tickets").session(kitchen)).andExpect(status().isOk());
        mvc.perform(get("/api/staff/riders").session(kitchen)).andExpect(status().isForbidden());
    }

    @Test
    void customersCannotSeeOtherCustomersOrders() throws Exception {
        Long emmasOrder = orders.findByCustomerIdOrderByPlacedAtDesc(user("emma@crave.test").getId(),
                org.springframework.data.domain.PageRequest.of(0, 1)).getContent().get(0).getId();
        MockHttpSession liam = login("liam@crave.test", "Customer@123");
        mvc.perform(get("/api/orders/" + emmasOrder).session(liam))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Order information is unavailable."));
    }

    @Test
    void managerNeedsAOneTimeCodeAndThreeWrongCodesBurnIt() throws Exception {
        String body = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"maya@crave.test\",\"password\":\"Manager@123\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OTP_REQUIRED"))
                .andReturn().getResponse().getContentAsString();
        JsonNode challenge = json.readTree(body);
        String id = challenge.get("challengeId").asText();
        String code = challenge.get("demoCode").asText();
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/api/auth/verify-otp").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"challengeId\":\"" + id + "\",\"code\":\"" + wrong + "\"}"))
                    .andExpect(status().isUnauthorized());
        }
        // even the right code no longer works
        mvc.perform(post("/api/auth/verify-otp").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"challengeId\":\"" + id + "\",\"code\":\"" + code + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void managerSignsInWithCorrectCode() throws Exception {
        MockHttpSession s = new MockHttpSession();
        JsonNode c = json.readTree(mvc.perform(post("/api/auth/login").session(s).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"maya@crave.test\",\"password\":\"Manager@123\"}")).andReturn().getResponse().getContentAsString());
        mvc.perform(post("/api/auth/verify-otp").session(s).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"challengeId\":\"" + c.get("challengeId").asText() + "\",\"code\":\"" + c.get("demoCode").asText() + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("MANAGER"));
        mvc.perform(get("/api/manager/dashboard").session(s)).andExpect(status().isOk())
                .andExpect(jsonPath("$.netSales").exists());
    }

    @Test
    void registrationRejectsDuplicateEmailAndMismatchedPasswords() throws Exception {
        String dup = "{\"firstName\":\"A\",\"lastName\":\"B\",\"email\":\"emma@crave.test\",\"phone\":\"2505551234\","
                + "\"password\":\"Secret123\",\"confirmPassword\":\"Secret123\",\"agreeTerms\":true}";
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(dup))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.email").value("An account with this email address already exists."));
        String mismatch = dup.replace("emma@crave.test", "new.person@example.com").replace("\"confirmPassword\":\"Secret123\"", "\"confirmPassword\":\"Other123\"");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(mismatch))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.confirmPassword").value("Passwords do not match."));
    }

    @Test
    void changingPasswordSignsOutOtherSessions() throws Exception {
        String reg = "{\"firstName\":\"Pat\",\"lastName\":\"Lee\",\"email\":\"pat.lee@example.com\",\"phone\":\"2505559876\","
                + "\"password\":\"Secret123\",\"confirmPassword\":\"Secret123\",\"agreeTerms\":true}";
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(reg))
                .andExpect(status().isCreated());
        MockHttpSession phone = login("pat.lee@example.com", "Secret123");
        MockHttpSession laptop = login("pat.lee@example.com", "Secret123");
        mvc.perform(post("/api/profile/password").session(laptop).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Secret123\",\"newPassword\":\"Better456\",\"confirmPassword\":\"Better456\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/profile").session(laptop)).andExpect(status().isOk());
        mvc.perform(get("/api/profile").session(phone)).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ ordering

    @Test
    void repeatedCheckoutSubmissionCreatesOnlyOneOrder() {
        User ava = user("ava.singh@example.com");
        carts.add(ava, new AddItem(item("Gelato Trio").getId(), 1, null, List.of()));
        long before = orders.count();
        String key = UUID.randomUUID().toString();
        CheckoutRequest req = new CheckoutRequest(key, PaymentMethod.CARD_ONLINE, card("4242424242424242"), null);
        OrderDto first = orderService.checkout(ava, req);
        OrderDto second = orderService.checkout(ava, req);
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(orders.count()).isEqualTo(before + 1);
        assertThat(carts.view(ava).items()).isEmpty();
    }

    @Test
    void declinedPaymentCreatesNoOrderKeepsCartAndReleasesHolds() {
        User lucas = user("lucas.brown@example.com");
        carts.add(lucas, new AddItem(item("Gelato Trio").getId(), 2, "extra cold", List.of()));
        BigDecimal reservedBefore = ingredient("Ice cream").getReserved();
        long before = orders.count();
        assertThatThrownBy(() -> orderService.checkout(lucas,
                new CheckoutRequest(UUID.randomUUID().toString(), PaymentMethod.CARD_ONLINE, card("4000000000000002"), null)))
                .isInstanceOf(ApiException.class).hasMessageContaining("declined");
        assertThat(orders.count()).isEqualTo(before);
        assertThat(carts.view(lucas).itemCount()).isEqualTo(2);
        assertThat(ingredient("Ice cream").getReserved()).isEqualByComparingTo(reservedBefore);
    }

    @Test
    void ingredientsAreDeductedExactlyOnceWhenFulfilled() {
        User sam = user("sam@crave.test");
        User kai = user("kai@crave.test");
        BigDecimal onHandBefore = ingredient("Ice cream").getOnHand();
        OrderDto o = orderService.staffCreate(sam, new StaffOrderRequest(UUID.randomUUID().toString(), FulfilmentType.PICKUP,
                null, "Walk-in", null, List.of(new StaffOrderLine(item("Gelato Trio").getId(), 1, null, List.of())),
                PaymentMethod.CASH, null));
        assertThat(o.status()).isEqualTo(OrderStatus.CONFIRMED);
        orderService.changeStatus(kai, o.id(), new StatusChange(OrderStatus.PREPARING, OrderStatus.CONFIRMED, null));
        orderService.changeStatus(kai, o.id(), new StatusChange(OrderStatus.READY, OrderStatus.PREPARING, null));
        orderService.changeStatus(sam, o.id(), new StatusChange(OrderStatus.COLLECTED, OrderStatus.READY, null));
        BigDecimal afterFirst = ingredient("Ice cream").getOnHand();
        assertThat(onHandBefore.subtract(afterFirst)).isEqualByComparingTo("0.15");
        // a repeated "collected" click does nothing
        orderService.changeStatus(sam, o.id(), new StatusChange(OrderStatus.COLLECTED, null, null));
        assertThat(ingredient("Ice cream").getOnHand()).isEqualByComparingTo(afterFirst);
    }

    @Test
    void kitchenCannotSkipStepsOrActOnStaleStatus() {
        User sam = user("sam@crave.test");
        User kai = user("kai@crave.test");
        OrderDto o = orderService.staffCreate(sam, new StaffOrderRequest(UUID.randomUUID().toString(), FulfilmentType.PICKUP,
                null, "Walk-in", null, List.of(new StaffOrderLine(item("Sparkling Water").getId(), 1, null, List.of())),
                PaymentMethod.PAY_AT_RESTAURANT, null));
        assertThatThrownBy(() -> orderService.changeStatus(kai, o.id(), new StatusChange(OrderStatus.READY, null, null)))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> orderService.changeStatus(kai, o.id(), new StatusChange(OrderStatus.PREPARING, OrderStatus.PLACED, null)))
                .hasMessageContaining("check the current status");
        assertThatThrownBy(() -> orderService.changeStatus(kai, o.id(), new StatusChange(OrderStatus.CANCELLED, null, "x")))
                .isInstanceOf(ApiException.class);
    }

    // ------------------------------------------------------------------ reservations

    @Test
    void simultaneousBookingsNeverDoubleBookATable() throws Exception {
        // Only one table seats 12, so two parties of 12 at the same time cannot both succeed.
        LocalDate day = LocalDate.now().plusDays(5);
        User a = user("mia.thompson@example.com");
        User b = user("ethan.gill@example.com");
        CountDownLatch go = new CountDownLatch(1);
        Callable<Boolean> bookA = () -> book(go, a, day);
        Callable<Boolean> bookB = () -> book(go, b, day);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<Boolean> fa = pool.submit(bookA);
        Future<Boolean> fb = pool.submit(bookB);
        go.countDown();
        int successes = (fa.get() ? 1 : 0) + (fb.get() ? 1 : 0);
        pool.shutdown();
        assertThat(successes).isEqualTo(1);
    }

    private boolean book(CountDownLatch go, User u, LocalDate day) throws InterruptedException {
        go.await();
        try {
            reservations.book(u, new ReservationRequest(day, LocalTime.of(19, 0), 12, null, null,
                    UUID.randomUUID().toString(), null, null));
            return true;
        } catch (ApiException e) {
            return false;
        }
    }

    @Test
    void reservationRulesAreEnforced() {
        User u = user("sophia.nguyen@example.com");
        LocalDate day = LocalDate.now().plusDays(3);
        assertThatThrownBy(() -> reservations.book(u, new ReservationRequest(day, LocalTime.of(19, 0), 13, null, null, null, null, null)))
                .hasMessageContaining("between 1 and 12");
        assertThatThrownBy(() -> reservations.book(u, new ReservationRequest(LocalDate.now().plusDays(31), LocalTime.of(19, 0), 2, null, null, null, null, null)))
                .hasMessageContaining("30 days");
        assertThatThrownBy(() -> reservations.book(u, new ReservationRequest(day, LocalTime.of(19, 15), 2, null, null, null, null, null)))
                .hasMessageContaining("half-hour");
        String key = UUID.randomUUID().toString();
        var first = reservations.book(u, new ReservationRequest(day, LocalTime.of(13, 0), 2, null, null, key, null, null));
        var again = reservations.book(u, new ReservationRequest(day, LocalTime.of(13, 0), 2, null, null, key, null, null));
        assertThat(again.reference()).isEqualTo(first.reference());
    }

    // ------------------------------------------------------------------ administration

    @Test
    void finalActiveManagerCannotBeDeactivated() {
        User maya = user("maya@crave.test");
        assertThatThrownBy(() -> employees.setActive(maya, maya.getId(), false))
                .hasMessageContaining("final active manager");
    }

    @Test
    void healthCheckIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }
}
