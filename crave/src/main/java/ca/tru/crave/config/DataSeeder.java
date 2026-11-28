package ca.tru.crave.config;

import ca.tru.crave.approval.ApprovalRepository;
import ca.tru.crave.approval.ApprovalRequest;
import ca.tru.crave.audit.AuditService;
import ca.tru.crave.cart.Promotion;
import ca.tru.crave.cart.PromotionRepository;
import ca.tru.crave.common.Money;
import ca.tru.crave.inventory.Ingredient;
import ca.tru.crave.inventory.IngredientRepository;
import ca.tru.crave.inventory.InventoryService;
import ca.tru.crave.inventory.InventoryTxn;
import ca.tru.crave.inventory.InventoryTxnRepository;
import ca.tru.crave.menu.Category;
import ca.tru.crave.menu.CategoryRepository;
import ca.tru.crave.menu.MenuItem;
import ca.tru.crave.menu.MenuItemRepository;
import ca.tru.crave.menu.MenuItemStatus;
import ca.tru.crave.menu.MenuService;
import ca.tru.crave.menu.ModifierGroup;
import ca.tru.crave.menu.ModifierOption;
import ca.tru.crave.menu.RecipeLine;
import ca.tru.crave.order.CustomerOrder;
import ca.tru.crave.order.FulfilmentType;
import ca.tru.crave.order.OrderIngredientHold;
import ca.tru.crave.order.OrderItem;
import ca.tru.crave.order.OrderRepository;
import ca.tru.crave.order.OrderStatus;
import ca.tru.crave.order.OrderStatusEvent;
import ca.tru.crave.order.Payment;
import ca.tru.crave.order.PaymentEnums.OrderSource;
import ca.tru.crave.order.PaymentEnums.PaymentMethod;
import ca.tru.crave.order.PaymentEnums.PaymentStatus;
import ca.tru.crave.order.PaymentRepository;
import ca.tru.crave.reservation.Reservation;
import ca.tru.crave.reservation.ReservationRepository;
import ca.tru.crave.reservation.ReservationStatus;
import ca.tru.crave.reservation.RestaurantTable;
import ca.tru.crave.reservation.RestaurantTableRepository;
import ca.tru.crave.reservation.TableSession;
import ca.tru.crave.reservation.TableSessionRepository;
import ca.tru.crave.review.Review;
import ca.tru.crave.review.ReviewRepository;
import ca.tru.crave.settings.RestaurantSettings;
import ca.tru.crave.settings.RestaurantSettingsRepository;
import ca.tru.crave.staff.Shift;
import ca.tru.crave.staff.ShiftRepository;
import ca.tru.crave.staff.TimeEntry;
import ca.tru.crave.staff.TimeEntryRepository;
import ca.tru.crave.support.FaqEntry;
import ca.tru.crave.support.FaqRepository;
import ca.tru.crave.support.SupportTicket;
import ca.tru.crave.support.TicketMessage;
import ca.tru.crave.support.TicketRepository;
import ca.tru.crave.user.Role;
import ca.tru.crave.user.User;
import ca.tru.crave.user.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads demo accounts, the menu, inventory and 30 days of realistic history the first time the
 * application starts on an empty database, so every dashboard and report has data for the presentation.
 */
@Component
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    public static final String CUSTOMER_PASSWORD = "Customer@123";
    public static final String STAFF_PASSWORD = "Staff@123";
    public static final String MANAGER_PASSWORD = "Manager@123";
    public static final String STAFF_PIN = "1234";

    private final UserRepository users;
    private final RestaurantSettingsRepository settingsRepo;
    private final CategoryRepository categories;
    private final MenuItemRepository menuItems;
    private final IngredientRepository ingredients;
    private final InventoryTxnRepository txns;
    private final InventoryService inventory;
    private final PromotionRepository promotions;
    private final RestaurantTableRepository tables;
    private final ReservationRepository reservations;
    private final TableSessionRepository sessions;
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final ReviewRepository reviews;
    private final FaqRepository faqs;
    private final TicketRepository tickets;
    private final ShiftRepository shifts;
    private final TimeEntryRepository timeEntries;
    private final ApprovalRepository approvals;
    private final AuditService audit;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final ZoneId zone;
    private final boolean enabled;

    private final Random rnd = new Random(3520);
    private final Map<String, Ingredient> ing = new HashMap<>();
    private final Map<String, MenuItem> menu = new LinkedHashMap<>();
    private final List<User> customers = new ArrayList<>();
    private User sam;
    private User kai;
    private User riya;
    private User rob;
    private User maya;
    private User emma;
    private User liam;
    private Instant now;

    public DataSeeder(UserRepository users, RestaurantSettingsRepository settingsRepo, CategoryRepository categories,
                      MenuItemRepository menuItems, IngredientRepository ingredients, InventoryTxnRepository txns,
                      InventoryService inventory, PromotionRepository promotions, RestaurantTableRepository tables,
                      ReservationRepository reservations, TableSessionRepository sessions, OrderRepository orders,
                      PaymentRepository payments, ReviewRepository reviews, FaqRepository faqs, TicketRepository tickets,
                      ShiftRepository shifts, TimeEntryRepository timeEntries, ApprovalRepository approvals,
                      AuditService audit, PasswordEncoder encoder, Clock clock, ZoneId zone,
                      @Value("${crave.seed:true}") boolean enabled) {
        this.users = users;
        this.settingsRepo = settingsRepo;
        this.categories = categories;
        this.menuItems = menuItems;
        this.ingredients = ingredients;
        this.txns = txns;
        this.inventory = inventory;
        this.promotions = promotions;
        this.tables = tables;
        this.reservations = reservations;
        this.sessions = sessions;
        this.orders = orders;
        this.payments = payments;
        this.reviews = reviews;
        this.faqs = faqs;
        this.tickets = tickets;
        this.shifts = shifts;
        this.timeEntries = timeEntries;
        this.approvals = approvals;
        this.audit = audit;
        this.encoder = encoder;
        this.clock = clock;
        this.zone = zone;
        this.enabled = enabled;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!enabled || users.count() > 0) {
            return;
        }
        log.info("Empty database - loading Crave demo data...");
        now = clock.instant();
        seedSettings();
        seedUsers();
        seedTables();
        seedInventory();
        seedMenu();
        seedPromotions();
        seedFaq();
        seedHistory();
        seedToday();
        seedReservations();
        seedStaffData();
        seedSupportAndApprovals();
        audit.recordSystem("DEMO_DATA_SEEDED", "Demo accounts, menu, inventory and 30 days of history loaded");
        log.info("Demo data ready: {} orders, {} reservations", orders.count(), reservations.count());
    }

    // ------------------------------------------------------------------ basics

    private void seedSettings() {
        RestaurantSettings s = new RestaurantSettings();
        s.setRestaurantName("Crave Kamloops");
        s.setAddress("805 TRU Way, Kamloops, BC V2C 0C8");
        s.setPhone("250-555-0142");
        s.setEmail("hello@crave.test");
        s.setTaxRate(new BigDecimal("0.0500"));
        s.setDeliveryFee(new BigDecimal("4.99"));
        s.setMinDeliverySubtotal(new BigDecimal("15.00"));
        s.setOpenTime(LocalTime.of(11, 0));
        s.setCloseTime(LocalTime.of(22, 0));
        s.setAcceptingOnlineOrders(true);
        s.setAutoConfirmOrders(false);
        s.setMaxActiveDeliveriesPerRider(2);
        s.setEstimatedPrepMinutes(20);
        s.setEstimatedDeliveryMinutes(25);
        s.setUpdatedBy("System");
        s.setUpdatedAt(now);
        settingsRepo.save(s);
    }

    private User user(String name, String email, String phone, Role role, String password, String pin) {
        User u = new User();
        u.setFullName(name);
        u.setEmail(email);
        u.setPhone(phone);
        u.setRole(role);
        u.setPasswordHash(encoder.encode(password));
        u.setPinHash(pin == null ? null : encoder.encode(pin));
        u.setCreatedAt(now.minus(Duration.ofDays(60)));
        return users.save(u);
    }

    private void seedUsers() {
        emma = user("Emma Wilson", "emma@crave.test", "2505550101", Role.CUSTOMER, CUSTOMER_PASSWORD, null);
        emma.setDefaultAddress("1250 Summit Dr, Kamloops, BC");
        liam = user("Liam Chen", "liam@crave.test", "2505550102", Role.CUSTOMER, CUSTOMER_PASSWORD, null);
        liam.setDefaultAddress("410 Victoria St, Kamloops, BC");
        customers.add(emma);
        customers.add(liam);
        String[] names = {"Noah Patel", "Olivia Martin", "Ava Singh", "Lucas Brown", "Mia Thompson", "Ethan Gill",
            "Sophia Nguyen", "Jacob Roy", "Isabella Clark", "Mason Dhillon", "Chloe Fraser", "Logan White",
            "Zoe Campbell", "Arjun Sandhu", "Grace Lee", "Owen Taylor"};
        for (int i = 0; i < names.length; i++) {
            String email = names[i].toLowerCase().replace(' ', '.') + "@example.com";
            User c = user(names[i], email, "25055502" + String.format("%02d", i), Role.CUSTOMER, CUSTOMER_PASSWORD, null);
            c.setDefaultAddress((100 + i * 37) + " " + new String[]{"Columbia St", "Battle St", "Tranquille Rd",
                "Seymour St", "Fortune Dr"}[i % 5] + ", Kamloops, BC");
            customers.add(c);
        }
        sam = user("Sam Ortiz", "sam@crave.test", "2505550201", Role.SERVICE, STAFF_PASSWORD, STAFF_PIN);
        kai = user("Kai Morgan", "kai@crave.test", "2505550202", Role.KITCHEN, STAFF_PASSWORD, STAFF_PIN);
        riya = user("Riya Sharma", "riya@crave.test", "2505550203", Role.RIDER, STAFF_PASSWORD, STAFF_PIN);
        rob = user("Rob Ellis", "rob@crave.test", "2505550204", Role.RIDER, STAFF_PASSWORD, STAFF_PIN);
        maya = user("Maya Reid", "maya@crave.test", "2505550205", Role.MANAGER, MANAGER_PASSWORD, STAFF_PIN);
    }

    private void seedTables() {
        Object[][] t = {{"T1", 2, "WINDOW"}, {"T2", 2, "WINDOW"}, {"T3", 4, "INDOOR"}, {"T4", 4, "INDOOR"},
            {"T5", 4, "INDOOR"}, {"T6", 6, "INDOOR"}, {"T7", 4, "OUTDOOR"}, {"T8", 6, "OUTDOOR"},
            {"T9", 8, "INDOOR"}, {"T10", 12, "INDOOR"}};
        for (Object[] row : t) {
            RestaurantTable table = new RestaurantTable();
            table.setLabel((String) row[0]);
            table.setCapacity((Integer) row[1]);
            table.setZone(RestaurantTable.Zone.valueOf((String) row[2]));
            tables.save(table);
        }
    }

    private void seedInventory() {
        Object[][] rows = {
            {"Burger buns", "pcs", "140", "30", "120"}, {"Beef patties", "pcs", "90", "20", "80"},
            {"Chicken breast", "pcs", "70", "15", "60"}, {"Cheddar", "kg", "6", "1.5", "5"},
            {"Mozzarella", "kg", "4.2", "5", "10"}, {"Lettuce", "kg", "5", "1", "5"},
            {"Tomatoes", "kg", "8", "2", "6"}, {"Potatoes", "kg", "45", "8", "40"},
            {"Pizza dough", "pcs", "60", "12", "50"}, {"Tomato sauce", "L", "14", "3", "10"},
            {"Rice", "kg", "25", "5", "20"}, {"Salmon fillet", "pcs", "0", "6", "24"},
            {"Mushrooms", "kg", "6", "1.5", "5"}, {"Pasta", "kg", "15", "3", "10"},
            {"Romaine", "kg", "4", "1", "4"}, {"Chocolate", "kg", "5", "1", "4"},
            {"Ice cream", "L", "10", "2", "8"}, {"Lemons", "pcs", "80", "15", "60"},
            {"Coffee beans", "kg", "6", "1", "5"}, {"Milk", "L", "20", "5", "20"},
            {"Avocado", "pcs", "30", "8", "24"}, {"Tofu", "kg", "6", "1.5", "5"}, {"Bacon", "kg", "4", "1", "4"}};
        for (Object[] r : rows) {
            Ingredient i = new Ingredient();
            i.setName((String) r[0]);
            i.setUnit((String) r[1]);
            i.setOnHand(new BigDecimal((String) r[2]));
            i.setLowStockThreshold(new BigDecimal((String) r[3]));
            i.setReorderQuantity(new BigDecimal((String) r[4]));
            ingredients.save(i);
            ing.put(i.getName(), i);
            if (i.getOnHand().signum() > 0) {
                txns.save(new InventoryTxn(i, InventoryTxn.Type.RECEIPT, i.getOnHand(), null, "Opening stock",
                        "Maya Reid", now.minus(Duration.ofDays(2))));
            }
        }
    }

    // ------------------------------------------------------------------ menu

    private Category category(String name, int order) {
        Category c = new Category();
        c.setName(name);
        c.setSortOrder(order);
        return categories.save(c);
    }

    private MenuItem item(Category c, String name, String price, String emoji, String allergens, String tags,
                          String description, Object... recipe) {
        MenuItem m = new MenuItem();
        m.setCategory(c);
        m.setName(name);
        m.setPrice(new BigDecimal(price));
        m.setEmoji(emoji);
        m.setAllergens(allergens);
        m.setTags(tags);
        m.setDescription(description);
        m.setSortOrder(menu.size());
        m.setUpdatedAt(now);
        m.setUpdatedBy("Maya Reid");
        for (int i = 0; i < recipe.length; i += 2) {
            RecipeLine line = new RecipeLine();
            line.setMenuItem(m);
            line.setIngredient(ing.get((String) recipe[i]));
            line.setQuantity(new BigDecimal((String) recipe[i + 1]));
            m.getRecipe().add(line);
        }
        menu.put(name, m);
        return m;
    }

    /** options: name, priceDelta, [ingredient, qty] separated by "|" e.g. "Large|2.00|Potatoes|0.15". */
    private void group(MenuItem m, String name, boolean required, int max, String... options) {
        ModifierGroup g = new ModifierGroup();
        g.setMenuItem(m);
        g.setName(name);
        g.setRequired(required);
        g.setMaxSelect(max);
        g.setSortOrder(m.getModifierGroups().size());
        for (String spec : options) {
            String[] p = spec.split("\\|");
            ModifierOption o = new ModifierOption();
            o.setGroup(g);
            o.setName(p[0]);
            o.setPriceDelta(new BigDecimal(p[1]));
            o.setSortOrder(g.getOptions().size());
            if (p.length == 4) {
                o.setIngredient(ing.get(p[2]));
                o.setIngredientQuantity(new BigDecimal(p[3]));
            }
            g.getOptions().add(o);
        }
        m.getModifierGroups().add(g);
    }

    private void seedMenu() {
        Category starters = category("Starters", 1);
        Category burgers = category("Burgers", 2);
        Category mains = category("Bowls & Mains", 3);
        Category pizza = category("Pizza", 4);
        Category desserts = category("Desserts", 5);
        Category drinks = category("Drinks", 6);

        MenuItem bread = item(starters, "Garlic Bread", "7.50", "🥖", "Gluten, Dairy", "Vegetarian",
                "Toasted sourdough with roasted garlic butter and herbs.", "Pizza dough", "0.5");
        group(bread, "Extras", false, 1, "Add mozzarella|1.50|Mozzarella|0.05");

        MenuItem fries = item(starters, "Crispy Fries", "6.00", "🍟", null, "Vegan",
                "Hand-cut Kennebec fries with sea salt.", "Potatoes", "0.25");
        group(fries, "Size", true, 1, "Regular|0.00", "Large|2.00|Potatoes|0.15");
        group(fries, "Dips", false, 2, "Ketchup|0.00", "Garlic aioli|1.00", "Chipotle mayo|1.00");

        MenuItem caesar = item(starters, "Caesar Salad", "11.50", "🥗", "Dairy, Eggs, Fish", null,
                "Crisp romaine, parmesan, croutons and house Caesar dressing.", "Romaine", "0.2");
        group(caesar, "Add protein", false, 2, "Grilled chicken|4.00|Chicken breast|1", "Avocado|2.50|Avocado|1");

        MenuItem soup = item(starters, "Pumpkin Soup", "8.00", "🎃", "Dairy", "Vegetarian,Seasonal",
                "Roasted pumpkin, coconut cream and toasted seeds. Back in the fall.");
        soup.setStatus(MenuItemStatus.DISABLED);

        String[] side = {"Fries|0.00|Potatoes|0.2", "Side salad|1.00|Romaine|0.1"};
        MenuItem smash = item(burgers, "Classic Smash Burger", "16.00", "🍔", "Gluten, Dairy", null,
                "Two smashed beef patties, cheddar, lettuce, tomato and Crave sauce.",
                "Burger buns", "1", "Beef patties", "1", "Cheddar", "0.03", "Lettuce", "0.03", "Tomatoes", "0.04");
        group(smash, "Side", true, 1, side);
        group(smash, "Extras", false, 3, "Extra patty|4.50|Beef patties|1", "Bacon|2.50|Bacon|0.04",
                "Extra cheese|1.00|Cheddar|0.03");

        MenuItem chicken = item(burgers, "Crispy Chicken Burger", "15.50", "🍗", "Gluten, Eggs", null,
                "Buttermilk fried chicken, slaw and pickles on a brioche bun.",
                "Burger buns", "1", "Chicken breast", "1", "Lettuce", "0.03");
        group(chicken, "Spice level", true, 1, "Mild|0.00", "Medium|0.00", "Hot|0.00");
        group(chicken, "Side", true, 1, side);

        MenuItem truffle = item(burgers, "Truffle Mushroom Burger", "18.00", "🍄", "Gluten, Dairy", "Vegetarian",
                "Portobello, truffle mayo, swiss and caramelised onions.",
                "Burger buns", "1", "Mushrooms", "0.15", "Cheddar", "0.03");
        group(truffle, "Side", true, 1, side);

        MenuItem teriyaki = item(mains, "Teriyaki Chicken Bowl", "16.50", "🍱", "Soy, Sesame, Gluten", null,
                "Glazed chicken thigh, rice, edamame, pickled veg and sesame.",
                "Rice", "0.2", "Chicken breast", "1");
        group(teriyaki, "Base", true, 1, "White rice|0.00", "Brown rice|1.00");
        group(teriyaki, "Add-ons", false, 1, "Avocado|2.50|Avocado|1");

        MenuItem tofu = item(mains, "Spicy Tofu Bowl", "15.00", "🥢", "Soy", "Vegan,Spicy",
                "Crispy tofu, gochujang glaze, rice, kimchi and greens.", "Rice", "0.2", "Tofu", "0.15");
        group(tofu, "Spice level", true, 1, "Mild|0.00", "Medium|0.00", "Hot|0.00");

        item(mains, "Grilled Salmon", "24.00", "🐟", "Fish", "Gluten-free",
                "Pacific salmon, herb potatoes, lemon butter and greens.", "Salmon fillet", "1", "Potatoes", "0.2");

        MenuItem pasta = item(mains, "Spicy Arrabbiata", "17.00", "🍝", "Gluten", "Vegetarian,Spicy",
                "Penne in a fiery tomato, garlic and chili sauce.", "Pasta", "0.15", "Tomato sauce", "0.15");
        group(pasta, "Add protein", false, 1, "Grilled chicken|4.00|Chicken breast|1");

        String[] size = {"12 inch|0.00", "16 inch|6.00|Mozzarella|0.1"};
        MenuItem marg = item(pizza, "Margherita Pizza", "17.50", "🍕", "Gluten, Dairy", "Vegetarian",
                "San Marzano tomato, fior di latte, basil and olive oil.",
                "Pizza dough", "1", "Tomato sauce", "0.1", "Mozzarella", "0.15");
        group(marg, "Size", true, 1, size);
        group(marg, "Crust", true, 1, "Classic|0.00", "Gluten-free|3.00");

        MenuItem pep = item(pizza, "Pepperoni Pizza", "19.50", "🍕", "Gluten, Dairy", null,
                "Tomato, mozzarella and crispy cup pepperoni.",
                "Pizza dough", "1", "Tomato sauce", "0.1", "Mozzarella", "0.15");
        group(pep, "Size", true, 1, size);

        MenuItem lava = item(desserts, "Chocolate Lava Cake", "9.50", "🍫", "Gluten, Dairy, Eggs", null,
                "Warm molten chocolate cake with a scoop of vanilla gelato.", "Chocolate", "0.08", "Ice cream", "0.05");
        group(lava, "Extras", false, 1, "Extra scoop|2.00|Ice cream|0.05");

        item(desserts, "Gelato Trio", "8.00", "🍨", "Dairy", "Vegetarian",
                "Three scoops: vanilla bean, pistachio and dark chocolate.", "Ice cream", "0.15");

        MenuItem lemonade = item(drinks, "Fresh Lemonade", "5.00", "🍋", null, "Vegan",
                "Squeezed to order with cane sugar and mint.", "Lemons", "2");
        group(lemonade, "Size", true, 1, "Regular|0.00", "Large|1.50|Lemons|1");

        MenuItem latte = item(drinks, "Iced Latte", "5.50", "☕", "Dairy", null,
                "Double espresso over ice with your choice of milk.", "Coffee beans", "0.02", "Milk", "0.25");
        group(latte, "Milk", true, 1, "Dairy|0.00", "Oat|0.75");

        item(drinks, "Sparkling Water", "3.00", "💧", null, "Vegan", "Chilled 500 ml sparkling spring water.");

        menuItems.saveAll(menu.values());
    }

    private void seedPromotions() {
        promo("WELCOME10", "10% off your order", Promotion.Type.PERCENT, "10", "0", -30, 60);
        promo("CRAVE5", "$5 off orders over $30", Promotion.Type.FIXED, "5", "30", -30, 60);
        promo("SUMMER20", "20% off summer menu (expired)", Promotion.Type.PERCENT, "20", "0", -120, -40);
    }

    private void promo(String code, String desc, Promotion.Type type, String value, String min, int fromDays, int toDays) {
        Promotion p = new Promotion();
        p.setCode(code);
        p.setDescription(desc);
        p.setType(type);
        p.setDiscountValue(new BigDecimal(value));
        p.setMinSubtotal(new BigDecimal(min));
        LocalDate today = LocalDate.now(clock);
        p.setValidFrom(today.plusDays(fromDays));
        p.setValidTo(today.plusDays(toDays));
        promotions.save(p);
    }

    private void seedFaq() {
        String[][] f = {
            {"Ordering", "How do I place an order?", "Open Menu, choose a dish, pick any required options, set the quantity (1-20) and tap Add to cart. Then open your cart, choose dine-in, pickup or delivery and check out."},
            {"Ordering", "Can I change my order after placing it?", "You can cancel an order yourself while it is still 'Placed'. Once the restaurant confirms it, please call us and we will do our best to help."},
            {"Ordering", "Why is an item marked Sold out?", "Items are marked sold out automatically when we run out of an ingredient, so you never order something we cannot make."},
            {"Payments", "Which payment methods are accepted?", "Pay online by card at checkout, or choose Pay at restaurant for pickup and dine-in orders. Delivery orders are paid online."},
            {"Payments", "My payment failed - was I charged?", "No. If a payment is declined, no order is created and your cart is kept so you can try again."},
            {"Delivery", "How far do you deliver?", "We deliver across Kamloops. Delivery orders need a $15 minimum subtotal and a $4.99 delivery fee applies."},
            {"Reservations", "How far ahead can I book a table?", "Up to 30 days ahead, for 1 to 12 guests. Each booking holds the table for 90 minutes."},
            {"Reservations", "Can I cancel a reservation?", "Yes - open Reservations and tap Cancel on any upcoming booking."},
            {"Account", "How do I change my password?", "Open Profile and use Change password. For your security, any other signed-in devices are signed out."},
            {"Allergies", "Do you list allergens?", "Yes. Every dish shows its allergens, and you can add preparation notes (up to 200 characters) that go straight to the kitchen."}};
        int i = 0;
        for (String[] row : f) {
            FaqEntry e = new FaqEntry();
            e.setCategory(row[0]);
            e.setQuestion(row[1]);
            e.setAnswer(row[2]);
            e.setSortOrder(i++);
            faqs.save(e);
        }
    }

    // ------------------------------------------------------------------ orders

    private record Line(MenuItem item, int qty, List<ModifierOption> options, String notes, BigDecimal unitOverride) {
    }

    private Line line(String name, int qty, String... optionNames) {
        MenuItem m = menu.get(name);
        List<ModifierOption> opts = new ArrayList<>();
        for (ModifierGroup g : m.getModifierGroups()) {
            for (ModifierOption o : g.getOptions()) {
                for (String n : optionNames) {
                    if (o.getName().equals(n)) {
                        opts.add(o);
                    }
                }
            }
            if (g.isRequired() && g.getOptions().stream().noneMatch(opts::contains)) {
                opts.add(g.getOptions().get(rnd.nextInt(g.getOptions().size())));
            }
        }
        return new Line(m, qty, opts, null, null);
    }

    private Line randomLine() {
        List<MenuItem> list = menu.values().stream().filter(m -> m.getStatus() == MenuItemStatus.ACTIVE).toList();
        MenuItem m = list.get(rnd.nextInt(list.size()));
        return line(m.getName(), rnd.nextInt(10) < 8 ? 1 : 2);
    }

    private CustomerOrder buildOrder(User customer, String walkInName, FulfilmentType type, Instant placedAt,
                                     List<Line> lines, String promo) {
        CustomerOrder o = new CustomerOrder();
        o.setOrderNumber("TMP-" + rnd.nextInt(Integer.MAX_VALUE));
        o.setSource(customer == null ? OrderSource.STAFF : OrderSource.ONLINE);
        o.setCustomer(customer);
        o.setCustomerName(customer == null ? walkInName : customer.getFullName());
        o.setCustomerPhone(customer == null ? null : customer.getPhone());
        o.setFulfilment(type);
        if (type == FulfilmentType.DELIVERY) {
            o.setDeliveryAddress(customer.getDefaultAddress());
        }
        if (type == FulfilmentType.DINE_IN) {
            o.setTableLabel("T" + (1 + rnd.nextInt(10)));
        }
        BigDecimal subtotal = Money.ZERO;
        for (Line l : lines) {
            BigDecimal unit = l.unitOverride() != null ? l.unitOverride()
                    : l.item().getPrice().add(l.options().stream().map(ModifierOption::getPriceDelta).reduce(BigDecimal.ZERO, BigDecimal::add));
            OrderItem oi = new OrderItem();
            oi.setOrder(o);
            oi.setMenuItemId(l.item().getId());
            oi.setItemName(l.item().getName());
            oi.setEmoji(l.item().getEmoji());
            oi.setUnitPrice(Money.of(unit));
            oi.setQuantity(l.qty());
            oi.setModifiersText(String.join(", ", l.options().stream().map(ModifierOption::getName).toList()));
            oi.setOptionIds(String.join(",", l.options().stream().map(x -> String.valueOf(x.getId())).toList()));
            oi.setNotes(l.notes());
            oi.setAllergens(l.item().getAllergens());
            oi.setLineTotal(Money.of(unit.multiply(BigDecimal.valueOf(l.qty()))));
            o.getItems().add(oi);
            subtotal = subtotal.add(oi.getLineTotal());
        }
        BigDecimal discount = Money.ZERO;
        if ("WELCOME10".equals(promo)) {
            discount = subtotal.multiply(new BigDecimal("0.10")).setScale(2, RoundingMode.HALF_UP);
            o.setPromoCode(promo);
        }
        BigDecimal fee = type == FulfilmentType.DELIVERY ? new BigDecimal("4.99") : Money.ZERO;
        BigDecimal tax = subtotal.subtract(discount).add(fee).multiply(new BigDecimal("0.05")).setScale(2, RoundingMode.HALF_UP);
        o.setSubtotal(subtotal);
        o.setDiscount(discount);
        o.setDeliveryFee(fee);
        o.setTax(tax);
        o.setTotal(subtotal.subtract(discount).add(fee).add(tax));
        o.setTaxRate(new BigDecimal("0.0500"));
        o.setPlacedAt(placedAt);
        o.setUpdatedAt(placedAt);
        o.setStatus(OrderStatus.PLACED);
        o.setPaymentStatus(PaymentStatus.UNPAID);
        o.setPaymentMethod(type == FulfilmentType.DELIVERY || (customer != null && rnd.nextInt(10) < 7)
                ? PaymentMethod.CARD_ONLINE : PaymentMethod.PAY_AT_RESTAURANT);
        o.setEstimatedReadyAt(placedAt.plus(Duration.ofMinutes(20)));
        event(o, OrderStatus.PLACED, customer == null ? sam : customer, placedAt, customer == null ? "Entered by staff" : "Order placed online");
        return o;
    }

    private void event(CustomerOrder o, OrderStatus s, User actor, Instant at, String note) {
        o.getEvents().add(new OrderStatusEvent(o, s, note, actor.getFullName(), actor.getRole().name(), at));
    }

    private void pay(CustomerOrder o, PaymentMethod method, Instant at, User by) {
        Payment p = new Payment();
        p.setOrder(o);
        p.setKind(Payment.Kind.CHARGE);
        p.setMethod(method);
        p.setAmount(o.getTotal());
        p.setCardLast4(method == PaymentMethod.CARD_ONLINE ? "4242" : null);
        p.setReference("SIM-" + Integer.toHexString(rnd.nextInt()).toUpperCase());
        p.setProcessedBy(by.getFullName());
        p.setCreatedAt(at);
        o.setPaymentMethod(method);
        o.setPaymentStatus(PaymentStatus.PAID);
        pendingPayments.add(p);
    }

    private final List<Payment> pendingPayments = new ArrayList<>();

    /** Walks an order forward through the life cycle up to {@code target}, with realistic timings. */
    private void advance(CustomerOrder o, OrderStatus target, User rider) {
        Instant t = o.getPlacedAt();
        if (o.getPaymentMethod() == PaymentMethod.CARD_ONLINE) {
            pay(o, PaymentMethod.CARD_ONLINE, t, o.getCustomer() == null ? sam : o.getCustomer());
        }
        if (target == OrderStatus.PLACED) {
            return;
        }
        t = t.plusSeconds(60 + rnd.nextInt(180));
        o.setStatus(OrderStatus.CONFIRMED);
        o.setConfirmedAt(t);
        o.setEstimatedReadyAt(t.plus(Duration.ofMinutes(20)));
        event(o, OrderStatus.CONFIRMED, sam, t, null);
        if (target == OrderStatus.CONFIRMED) {
            return;
        }
        t = t.plusSeconds(60 + rnd.nextInt(240));
        o.setStatus(OrderStatus.PREPARING);
        o.setPrepStartedAt(t);
        event(o, OrderStatus.PREPARING, kai, t, null);
        if (target == OrderStatus.PREPARING) {
            return;
        }
        t = t.plusSeconds(60L * (9 + rnd.nextInt(14)));
        o.setStatus(OrderStatus.READY);
        o.setReadyAt(t);
        event(o, OrderStatus.READY, kai, t, null);
        if (rider != null) {
            o.setRider(rider);
        }
        if (target == OrderStatus.READY) {
            return;
        }
        switch (o.getFulfilment()) {
            case DELIVERY -> {
                User r = rider != null ? rider : (rnd.nextBoolean() ? riya : rob);
                o.setRider(r);
                t = t.plusSeconds(60L * (2 + rnd.nextInt(8)));
                o.setStatus(OrderStatus.OUT_FOR_DELIVERY);
                o.setOutForDeliveryAt(t);
                event(o, OrderStatus.OUT_FOR_DELIVERY, r, t, null);
                if (target == OrderStatus.OUT_FOR_DELIVERY) {
                    return;
                }
                t = t.plusSeconds(60L * (12 + rnd.nextInt(18)));
                complete(o, OrderStatus.DELIVERED, r, t);
            }
            case PICKUP -> {
                t = t.plusSeconds(60L * (3 + rnd.nextInt(12)));
                if (o.getPaymentStatus() == PaymentStatus.UNPAID) {
                    pay(o, rnd.nextBoolean() ? PaymentMethod.CASH : PaymentMethod.CARD_TERMINAL, t, sam);
                }
                complete(o, OrderStatus.COLLECTED, sam, t);
            }
            case DINE_IN -> {
                t = t.plusSeconds(60L * (2 + rnd.nextInt(4)));
                if (o.getPaymentStatus() == PaymentStatus.UNPAID) {
                    pay(o, rnd.nextBoolean() ? PaymentMethod.CASH : PaymentMethod.CARD_TERMINAL, t, sam);
                }
                complete(o, OrderStatus.SERVED, sam, t);
            }
        }
    }

    private void complete(CustomerOrder o, OrderStatus s, User by, Instant t) {
        o.setStatus(s);
        o.setCompletedAt(t);
        o.setUpdatedAt(t);
        o.setInventoryDeducted(true);
        event(o, s, by, t, null);
    }

    private CustomerOrder save(CustomerOrder o) {
        orders.saveAndFlush(o);
        o.setOrderNumber("CRV-" + (1000 + o.getId()));
        payments.saveAll(pendingPayments);
        pendingPayments.clear();
        return o;
    }

    private static final int[] HOUR_WEIGHTS = {3, 7, 5, 2, 2, 3, 6, 8, 7, 4, 2}; // 11:00 .. 21:00
    private static final String[] COMMENTS = {"Amazing burger, will be back!", "Food was hot and delivery was quick.",
        "Loved the lemonade.", "Great service from the staff.", "Pizza was a little cold on arrival.",
        "Perfect spice level on the tofu bowl.", "Generous portions.", "Waited a bit longer than expected.",
        null, null, "Best lava cake in Kamloops.", "Fries were soggy this time."};

    private int weightedHour() {
        int total = 0;
        for (int w : HOUR_WEIGHTS) {
            total += w;
        }
        int r = rnd.nextInt(total);
        for (int i = 0; i < HOUR_WEIGHTS.length; i++) {
            r -= HOUR_WEIGHTS[i];
            if (r < 0) {
                return 11 + i;
            }
        }
        return 18;
    }

    private void seedHistory() {
        LocalDate today = LocalDate.now(clock);
        for (int d = 30; d >= 1; d--) {
            LocalDate day = today.minusDays(d);
            boolean weekend = day.getDayOfWeek().getValue() >= 5;
            int count = (weekend ? 13 : 8) + rnd.nextInt(6);
            for (int i = 0; i < count; i++) {
                Instant placed = day.atTime(weightedHour(), rnd.nextInt(60)).atZone(zone).toInstant();
                historicalOrder(placed, null);
            }
        }
        // Emma's history - used to demo order history, reorder (salmon now sold out, burger price rose) and reviews.
        LocalDate d1 = today.minusDays(9);
        List<Line> emmaLines = List.of(
                new Line(menu.get("Classic Smash Burger"), 1, line("Classic Smash Burger", 1, "Fries").options(), "No pickles please", new BigDecimal("15.00")),
                line("Grilled Salmon", 1), line("Fresh Lemonade", 2, "Regular"));
        CustomerOrder e1 = buildOrder(emma, null, FulfilmentType.DELIVERY, d1.atTime(18, 42).atZone(zone).toInstant(), emmaLines, null);
        advance(e1, OrderStatus.DELIVERED, riya);
        save(e1);
        review(e1, 5, "Salmon was perfect - shame it's sold out right now!", d1);

        CustomerOrder e2 = buildOrder(emma, null, FulfilmentType.PICKUP, today.minusDays(3).atTime(12, 15).atZone(zone).toInstant(),
                List.of(line("Margherita Pizza", 1, "12 inch", "Classic"), line("Iced Latte", 1, "Oat")), null);
        advance(e2, OrderStatus.COLLECTED, null);
        save(e2); // deliberately left without a review so the review flow can be demonstrated
    }

    private CustomerOrder historicalOrder(Instant placed, User forced) {
        int f = rnd.nextInt(100);
        FulfilmentType type = f < 35 ? FulfilmentType.DINE_IN : f < 70 ? FulfilmentType.PICKUP : FulfilmentType.DELIVERY;
        User customer = forced;
        if (customer == null && !(type == FulfilmentType.DINE_IN && rnd.nextBoolean())) {
            // a few loyal customers order often, which gives a realistic repeat-customer rate
            customer = rnd.nextInt(10) < 5 ? customers.get(rnd.nextInt(6)) : customers.get(rnd.nextInt(customers.size()));
        }
        if (customer == null && type == FulfilmentType.DELIVERY) {
            type = FulfilmentType.PICKUP;
        }
        List<Line> lines = new ArrayList<>();
        int n = 1 + rnd.nextInt(4);
        for (int i = 0; i < n; i++) {
            lines.add(randomLine());
        }
        String promo = customer != null && rnd.nextInt(10) == 0 ? "WELCOME10" : null;
        CustomerOrder o = buildOrder(customer, "Walk-in", type, placed, lines, promo);
        boolean cancel = rnd.nextInt(100) < 4;
        if (cancel) {
            advance(o, OrderStatus.CONFIRMED, null);
            Instant t = o.getConfirmedAt().plusSeconds(120);
            o.setStatus(OrderStatus.CANCELLED);
            o.setCancelledAt(t);
            o.setCancelReason("Customer requested cancellation");
            o.setHoldsReleased(true);
            event(o, OrderStatus.CANCELLED, sam, t, o.getCancelReason());
            if (o.getPaymentStatus() == PaymentStatus.PAID) {
                o.setRefundedAmount(o.getTotal());
                o.setPaymentStatus(PaymentStatus.REFUNDED);
            }
            save(o);
            return o;
        }
        advance(o, OrderStatus.SERVED, null);
        if (rnd.nextInt(100) < 2 && o.getPaymentStatus() == PaymentStatus.PAID) {
            BigDecimal amt = o.getItems().get(0).getUnitPrice();
            o.setRefundedAmount(amt);
            o.setPaymentStatus(PaymentStatus.PARTIALLY_REFUNDED);
        }
        save(o);
        if (o.getFulfilment() == FulfilmentType.DINE_IN) {
            RestaurantTable table = tables.findByLabelIgnoreCase(o.getTableLabel()).orElseThrow();
            TableSession s = new TableSession();
            s.setDiningTable(table);
            s.setPartySize(1 + rnd.nextInt(Math.min(table.getCapacity(), 6)));
            s.setGuestName(o.getCustomerName());
            s.setSeatedAt(o.getPlacedAt().minusSeconds(300));
            s.setClearedAt(o.getCompletedAt().plusSeconds(60L * (25 + rnd.nextInt(30))));
            s.setSeatedBy(sam.getFullName());
            sessions.save(s);
        }
        if (o.getCustomer() != null && rnd.nextInt(100) < 40) {
            int r = rnd.nextInt(100);
            int stars = r < 50 ? 5 : r < 80 ? 4 : r < 92 ? 3 : r < 97 ? 2 : 1;
            review(o, stars, COMMENTS[rnd.nextInt(COMMENTS.length)], o.getPlacedAt().atZone(zone).toLocalDate());
        }
        return o;
    }

    private void review(CustomerOrder o, int stars, String comment, LocalDate day) {
        Review r = new Review();
        r.setOrder(o);
        r.setCustomer(o.getCustomer());
        r.setRating(stars);
        r.setComment(comment);
        r.setCreatedAt(o.getCompletedAt().plus(Duration.ofHours(2)));
        if (stars <= 2 && rnd.nextBoolean()) {
            r.setManagerReply("Sorry about this - we've shared your feedback with the team. Your next dessert is on us.");
            r.setRepliedBy(maya.getFullName());
            r.setRepliedAt(r.getCreatedAt().plus(Duration.ofHours(5)));
        }
        reviews.save(r);
    }

    /** Live orders in every stage so each role's screen has work to show. Holds are placed for real. */
    private void seedToday() {
        LocalDate today = LocalDate.now(clock);
        // A handful of completed orders earlier today for the dashboard.
        for (int i = 0; i < 9; i++) {
            Instant placed = now.minus(Duration.ofMinutes(90 + rnd.nextInt(240)));
            if (placed.atZone(zone).toLocalDate().equals(today)) {
                historicalOrder(placed, null);
            }
        }
        User noah = customers.get(2);
        User olivia = customers.get(3);
        User ava = customers.get(4);

        live(emma, null, FulfilmentType.DELIVERY, 14, OrderStatus.PREPARING, null,
                List.of(line("Teriyaki Chicken Bowl", 1, "Brown rice"), line("Crispy Fries", 1, "Large", "Garlic aioli"),
                        line("Fresh Lemonade", 1, "Large")), "Please ring the doorbell");
        live(liam, null, FulfilmentType.PICKUP, 3, OrderStatus.PLACED, PaymentMethod.PAY_AT_RESTAURANT,
                List.of(line("Classic Smash Burger", 2, "Fries", "Bacon"), line("Iced Latte", 1, "Dairy")), null);
        live(null, "Table T3", FulfilmentType.DINE_IN, 9, OrderStatus.CONFIRMED, PaymentMethod.CARD_TERMINAL,
                List.of(withNote(line("Spicy Arrabbiata", 2), "Nut allergy - no pesto"), line("Garlic Bread", 1),
                        line("Caesar Salad", 1, "Grilled chicken")), null);
        live(ava, null, FulfilmentType.PICKUP, 18, OrderStatus.PREPARING, PaymentMethod.CARD_ONLINE,
                List.of(line("Margherita Pizza", 1, "16 inch", "Classic"), line("Gelato Trio", 2)), null);
        live(noah, null, FulfilmentType.DELIVERY, 26, OrderStatus.READY, null,
                List.of(line("Crispy Chicken Burger", 1, "Hot", "Fries"), line("Chocolate Lava Cake", 1)), null);
        live(olivia, null, FulfilmentType.DELIVERY, 31, OrderStatus.READY, null,
                List.of(line("Pepperoni Pizza", 1, "12 inch"), line("Sparkling Water", 2)), "Leave at the front desk")
                .setRider(riya);
        live(customers.get(5), null, FulfilmentType.PICKUP, 24, OrderStatus.READY, PaymentMethod.PAY_AT_RESTAURANT,
                List.of(line("Spicy Tofu Bowl", 1, "Medium"), line("Fresh Lemonade", 1, "Regular")), null);
    }

    private Line withNote(Line l, String note) {
        return new Line(l.item(), l.qty(), l.options(), note, null);
    }

    private CustomerOrder live(User customer, String walkIn, FulfilmentType type, int minutesAgo, OrderStatus status,
                               PaymentMethod method, List<Line> lines, String note) {
        Instant placed = now.minus(Duration.ofMinutes(minutesAgo));
        CustomerOrder o = buildOrder(customer, walkIn, type, placed, lines, null);
        if (method != null) {
            o.setPaymentMethod(method == PaymentMethod.CARD_TERMINAL ? PaymentMethod.PAY_AT_RESTAURANT : method);
        }
        if (type == FulfilmentType.DINE_IN) {
            o.setTableLabel("T3");
        }
        o.setCustomerNote(note);
        // compress timings so live orders stay in the past
        advance(o, status, null);
        if (method == PaymentMethod.CARD_TERMINAL) {
            pay(o, PaymentMethod.CARD_TERMINAL, placed, sam);
        }
        clampFuture(o);
        o.setInventoryDeducted(false);
        save(o);
        Map<Long, BigDecimal> needs = new HashMap<>();
        for (Line l : lines) {
            MenuService.ingredientNeeds(l.item(), l.qty(), l.options()).forEach((k, v) -> needs.merge(k, v, BigDecimal::add));
        }
        inventory.hold(needs, o.getId(), o.getCustomerName());
        needs.forEach((k, v) -> o.getHolds().add(new OrderIngredientHold(o, ingredients.getReferenceById(k), v)));
        return o;
    }

    /** Keeps generated timestamps of live orders in the past. */
    private void clampFuture(CustomerOrder o) {
        Instant limit = now.minusSeconds(30);
        if (o.getConfirmedAt() != null && o.getConfirmedAt().isAfter(limit)) {
            o.setConfirmedAt(limit.minusSeconds(240));
        }
        if (o.getPrepStartedAt() != null && o.getPrepStartedAt().isAfter(limit)) {
            o.setPrepStartedAt(limit.minusSeconds(120));
        }
        if (o.getReadyAt() != null && o.getReadyAt().isAfter(limit)) {
            o.setReadyAt(limit);
        }
        o.setEstimatedReadyAt((o.getConfirmedAt() == null ? o.getPlacedAt() : o.getConfirmedAt()).plus(Duration.ofMinutes(20)));
        List<OrderStatusEvent> fixed = new ArrayList<>();
        for (OrderStatusEvent e : o.getEvents()) {
            Instant at = e.getOccurredAt().isAfter(limit) ? limit : e.getOccurredAt();
            fixed.add(new OrderStatusEvent(o, e.getStatus(), e.getNote(), e.getActorName(), e.getActorRole(), at));
        }
        o.getEvents().clear();
        o.getEvents().addAll(fixed);
        o.setUpdatedAt(limit);
    }

    // ------------------------------------------------------------------ reservations

    private void seedReservations() {
        LocalDate today = LocalDate.now(clock);
        LocalDateTime nowLocal = LocalDateTime.now(clock);
        reservation(emma, null, today.plusDays(1), LocalTime.of(19, 0), 4, "T3", RestaurantTable.Zone.WINDOW,
                "Birthday - quiet corner please", ReservationStatus.CONFIRMED);
        reservation(liam, null, today.plusDays(3), LocalTime.of(12, 30), 2, "T1", null, null, ReservationStatus.CONFIRMED);
        reservation(null, "Patel family", today, LocalTime.of(20, 0), 6, "T6", null, "High chair needed", ReservationStatus.CONFIRMED);
        reservation(customers.get(6), null, today, LocalTime.of(19, 30), 2, "T2", RestaurantTable.Zone.WINDOW, null, ReservationStatus.CONFIRMED);
        reservation(customers.get(7), null, today, LocalTime.of(18, 0), 4, "T7", RestaurantTable.Zone.OUTDOOR, null, ReservationStatus.CONFIRMED);
        for (int d = 2; d <= 12; d += 2) {
            User c = customers.get(2 + rnd.nextInt(customers.size() - 2));
            reservation(c, null, today.plusDays(d), LocalTime.of(17 + rnd.nextInt(3), rnd.nextBoolean() ? 0 : 30),
                    2 + rnd.nextInt(5), "T" + (4 + d / 2), null, null, ReservationStatus.CONFIRMED);
        }
        for (int d = 1; d <= 20; d++) {
            User c = customers.get(rnd.nextInt(customers.size()));
            reservation(c, null, today.minusDays(d), LocalTime.of(18, 0), 2 + rnd.nextInt(4), "T" + (3 + rnd.nextInt(5)),
                    null, null, d % 7 == 0 ? ReservationStatus.NO_SHOW : ReservationStatus.COMPLETED);
        }
        // A party seated right now from a reservation, plus a walk-in at T5.
        LocalDateTime seatedStart = nowLocal.minusMinutes(25).withSecond(0).withNano(0);
        Reservation seated = reservation(customers.get(8), null, seatedStart.toLocalDate(), seatedStart.toLocalTime(), 4,
                "T4", null, null, ReservationStatus.SEATED);
        occupy("T4", 4, seated.getGuestName(), seated, 20);
        occupy("T5", 3, "Walk-in", null, 35);
        occupy("T3", 2, "Table T3", null, 12);
    }

    private Reservation reservation(User customer, String guest, LocalDate date, LocalTime time, int party, String table,
                                    RestaurantTable.Zone pref, String notes, ReservationStatus status) {
        Reservation r = new Reservation();
        r.setReference("RSV-" + Integer.toString(100000 + rnd.nextInt(899999), 36).toUpperCase());
        r.setCustomer(customer);
        r.setGuestName(customer == null ? guest : customer.getFullName());
        r.setPhone(customer == null ? "2505550399" : customer.getPhone());
        r.setPartySize(party);
        r.setStartAt(date.atTime(time));
        r.setEndAt(date.atTime(time).plusMinutes(Reservation.DURATION_MINUTES));
        RestaurantTable t = tables.findByLabelIgnoreCase(table).orElseThrow();
        if (t.getCapacity() < party) {
            r.setPartySize(t.getCapacity());
        }
        r.setDiningTable(t);
        r.setSeatingPreference(pref);
        r.setNotes(notes);
        r.setStatus(status);
        r.setCreatedBy(customer == null ? sam.getFullName() : customer.getFullName());
        r.setCreatedAt(now.minus(Duration.ofDays(2)));
        return reservations.save(r);
    }

    private void occupy(String label, int party, String guest, Reservation r, int minutesAgo) {
        RestaurantTable t = tables.findByLabelIgnoreCase(label).orElseThrow();
        t.setStatus(RestaurantTable.Status.OCCUPIED);
        TableSession s = new TableSession();
        s.setDiningTable(t);
        s.setPartySize(party);
        s.setGuestName(guest);
        s.setReservation(r);
        s.setSeatedAt(now.minus(Duration.ofMinutes(minutesAgo)));
        s.setSeatedBy(sam.getFullName());
        sessions.save(s);
    }

    // ------------------------------------------------------------------ staff, support, approvals

    private void seedStaffData() {
        LocalDate today = LocalDate.now(clock);
        Object[][] plan = {{sam, 11, 19}, {kai, 11, 19}, {riya, 16, 22}, {rob, 16, 22}, {maya, 10, 18}};
        for (int d = 0; d < 7; d++) {
            for (Object[] p : plan) {
                if ((d + ((User) p[0]).getId().intValue()) % 6 == 0) {
                    continue; // a day off now and then
                }
                Shift s = new Shift();
                s.setEmployee((User) p[0]);
                s.setShiftDate(today.plusDays(d));
                s.setStartTime(LocalTime.of((Integer) p[1], 0));
                s.setEndTime(LocalTime.of((Integer) p[2], 0));
                s.setCreatedBy(maya.getFullName());
                s.setCreatedAt(now.minus(Duration.ofDays(3)));
                shifts.save(s);
            }
        }
        for (int d = 1; d <= 7; d++) {
            for (Object[] p : plan) {
                TimeEntry e = new TimeEntry();
                e.setEmployee((User) p[0]);
                LocalDate day = today.minusDays(d);
                e.setClockIn(day.atTime((Integer) p[1], rnd.nextInt(10)).atZone(zone).toInstant());
                e.setClockOut(day.atTime((Integer) p[2], rnd.nextInt(15)).atZone(zone).toInstant());
                timeEntries.save(e);
            }
        }
        // Riya is on shift right now so deliveries can be assigned to her; Rob is not clocked in.
        TimeEntry open = new TimeEntry();
        open.setEmployee(riya);
        open.setClockIn(now.minus(Duration.ofMinutes(75)));
        timeEntries.save(open);
    }

    private void seedSupportAndApprovals() {
        CustomerOrder liamLast = orders.findByCustomerIdOrderByPlacedAtDesc(liam.getId(),
                org.springframework.data.domain.PageRequest.of(0, 5)).stream()
                .filter(o -> o.getStatus().isFinal() && o.getStatus() != OrderStatus.CANCELLED).findFirst()
                .orElse(null);

        SupportTicket open = new SupportTicket();
        open.setTrackingNumber("SUP-" + (480000 + rnd.nextInt(10000)));
        open.setCustomer(liam);
        open.setCategory("Order issue");
        open.setSubject("Missing garlic aioli");
        open.setOrderNumber(liamLast == null ? null : liamLast.getOrderNumber());
        open.setCreatedAt(now.minus(Duration.ofHours(5)));
        open.setUpdatedAt(open.getCreatedAt());
        msg(open, liam.getFullName(), false, "My fries came without the garlic aioli I paid for.", open.getCreatedAt());
        tickets.save(open);

        SupportTicket closed = new SupportTicket();
        closed.setTrackingNumber("SUP-" + (470000 + rnd.nextInt(10000)));
        closed.setCustomer(emma);
        closed.setCategory("Reservation");
        closed.setSubject("Can you fit 14 people?");
        closed.setStatus(SupportTicket.Status.RESOLVED);
        closed.setCreatedAt(now.minus(Duration.ofDays(6)));
        msg(closed, emma.getFullName(), false, "Online booking only allows 12 - can we book for 14 next month?", closed.getCreatedAt());
        msg(closed, "Maya Reid (Crave)", true, "Absolutely - we've reserved T9 and T10 together for you. See you then!",
                closed.getCreatedAt().plus(Duration.ofHours(3)));
        closed.setUpdatedAt(closed.getCreatedAt().plus(Duration.ofHours(3)));
        tickets.save(closed);

        if (liamLast != null && liamLast.getPaymentStatus() == PaymentStatus.PAID) {
            ApprovalRequest refund = new ApprovalRequest();
            refund.setType(ApprovalRequest.Type.REFUND);
            refund.setOrderId(liamLast.getId());
            refund.setAmount(new BigDecimal("5.00"));
            refund.setReason("Missing paid add-on (garlic aioli)");
            refund.setSummary("Refund $5.00 on " + liamLast.getOrderNumber() + " (" + liamLast.getCustomerName() + ")");
            refund.setRequestedBy(sam);
            refund.setCreatedAt(now.minus(Duration.ofHours(4)));
            approvals.save(refund);
        }
        ApprovalRequest waste = new ApprovalRequest();
        waste.setType(ApprovalRequest.Type.STOCK_ADJUSTMENT);
        waste.setIngredientId(ing.get("Lettuce").getId());
        waste.setAmount(new BigDecimal("-0.5"));
        waste.setReason("Wilted - discarded at prep");
        waste.setSummary("Adjust Lettuce by -0.5 kg");
        waste.setRequestedBy(kai);
        waste.setCreatedAt(now.minus(Duration.ofHours(2)));
        approvals.save(waste);
    }

    private void msg(SupportTicket t, String author, boolean staff, String body, Instant at) {
        TicketMessage m = new TicketMessage();
        m.setTicket(t);
        m.setAuthorName(author);
        m.setFromStaff(staff);
        m.setBody(body);
        m.setCreatedAt(at);
        t.getMessages().add(m);
    }
}
