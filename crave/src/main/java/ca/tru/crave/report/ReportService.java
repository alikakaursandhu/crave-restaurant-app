package ca.tru.crave.report;

import ca.tru.crave.approval.ApprovalRepository;
import ca.tru.crave.approval.ApprovalRequest;
import ca.tru.crave.common.ApiException;
import ca.tru.crave.common.Money;
import ca.tru.crave.inventory.Ingredient;
import ca.tru.crave.inventory.IngredientRepository;
import ca.tru.crave.order.CustomerOrder;
import ca.tru.crave.order.FulfilmentType;
import ca.tru.crave.order.OrderItem;
import ca.tru.crave.order.OrderRepository;
import ca.tru.crave.order.OrderStatus;
import ca.tru.crave.reservation.Reservation;
import ca.tru.crave.reservation.ReservationRepository;
import ca.tru.crave.reservation.ReservationStatus;
import ca.tru.crave.reservation.RestaurantTableRepository;
import ca.tru.crave.reservation.TableSession;
import ca.tru.crave.reservation.TableSessionRepository;
import ca.tru.crave.review.Review;
import ca.tru.crave.review.ReviewRepository;
import ca.tru.crave.support.SupportTicket;
import ca.tru.crave.support.TicketRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manager dashboard (Manager FR 2), sales reports (FR 3) and operational analytics (FR 6).
 * All periods are calendar days in the restaurant's local time zone.
 */
@Service
public class ReportService {

    public static final int MAX_RANGE_DAYS = 366;

    private final OrderRepository orders;
    private final ReservationRepository reservations;
    private final IngredientRepository ingredients;
    private final ApprovalRepository approvals;
    private final TicketRepository tickets;
    private final TableSessionRepository tableSessions;
    private final RestaurantTableRepository tables;
    private final ReviewRepository reviews;
    private final Clock clock;
    private final ZoneId zone;

    public ReportService(OrderRepository orders, ReservationRepository reservations, IngredientRepository ingredients,
                         ApprovalRepository approvals, TicketRepository tickets, TableSessionRepository tableSessions,
                         RestaurantTableRepository tables, ReviewRepository reviews, Clock clock, ZoneId zone) {
        this.orders = orders;
        this.reservations = reservations;
        this.ingredients = ingredients;
        this.approvals = approvals;
        this.tickets = tickets;
        this.tableSessions = tableSessions;
        this.tables = tables;
        this.reviews = reviews;
        this.clock = clock;
        this.zone = zone;
    }

    // ------------------------------------------------------------------ shapes

    public record Totals(int orders, BigDecimal grossSales, BigDecimal discounts, BigDecimal refunds,
                         BigDecimal netSales, BigDecimal tax, BigDecimal deliveryFees, BigDecimal totalCollected) {
    }

    public record DayRow(LocalDate date, Totals totals) {
    }

    public record NamedTotal(String name, int count, BigDecimal amount) {
    }

    public record SalesReport(LocalDate from, LocalDate to, Totals totals, List<DayRow> days,
                              List<NamedTotal> byFulfilment, List<NamedTotal> byPayment, List<NamedTotal> topItems,
                              int cancelledOrders, Instant generatedAt) {
    }

    public record Alert(String level, String title, String detail, String link) {
    }

    public record Dashboard(LocalDate from, LocalDate to, BigDecimal netSales, Double netSalesChangePct,
                            int completedOrders, Double ordersChangePct, BigDecimal averageOrderValue,
                            int activeOrders, int upcomingReservations, int upcomingGuests, int lowStockCount,
                            int unresolvedAlerts, List<Alert> alerts, List<NamedTotal> salesByHour,
                            List<NamedTotal> topItems, Instant lastRefresh) {
    }

    public record Analytics(LocalDate from, LocalDate to, Double avgPrepMinutes, Double avgConfirmMinutes,
                            Double avgCompletionMinutes, int tableSeatings, Double avgSeatedMinutes,
                            Double turnsPerTablePerDay, int customers, int repeatCustomers, Double repeatCustomerRate,
                            Double averageRating, int ratingCount, List<NamedTotal> ratingDistribution,
                            List<NamedTotal> demandByHour, List<NamedTotal> demandByWeekday,
                            List<NamedTotal> fulfilmentMix, List<NamedTotal> topItems, Instant generatedAt) {
    }

    // ------------------------------------------------------------------ helpers

    private void checkRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw ApiException.badRequest("Choose a start and end date.");
        }
        if (to.isBefore(from)) {
            throw ApiException.field("to", "The end date must be on or after the start date.");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_RANGE_DAYS) {
            throw ApiException.field("from", "Reports can cover at most 366 days.");
        }
    }

    private List<CustomerOrder> ordersIn(LocalDate from, LocalDate to) {
        return orders.findByPlacedAtBetweenOrderByPlacedAtAsc(from.atStartOfDay(zone).toInstant(),
                to.plusDays(1).atStartOfDay(zone).toInstant());
    }

    private LocalDate localDate(Instant i) {
        return i.atZone(zone).toLocalDate();
    }

    static Totals totals(List<CustomerOrder> list) {
        List<CustomerOrder> sold = list.stream().filter(o -> o.getStatus() != OrderStatus.CANCELLED).toList();
        BigDecimal gross = sum(sold, CustomerOrder::getSubtotal);
        BigDecimal discounts = sum(sold, CustomerOrder::getDiscount);
        BigDecimal refunds = sum(sold, CustomerOrder::getRefundedAmount);
        BigDecimal tax = sum(sold, CustomerOrder::getTax);
        BigDecimal fees = sum(sold, CustomerOrder::getDeliveryFee);
        BigDecimal total = sum(sold, CustomerOrder::getTotal);
        return new Totals(sold.size(), gross, discounts, refunds, gross.subtract(discounts).subtract(refunds),
                tax, fees, total.subtract(refunds));
    }

    private static BigDecimal sum(List<CustomerOrder> list, Function<CustomerOrder, BigDecimal> f) {
        return list.stream().map(f).map(Money::nz).reduce(Money.ZERO, BigDecimal::add);
    }

    private static List<NamedTotal> topItems(List<CustomerOrder> list, int limit) {
        Map<String, int[]> qty = new LinkedHashMap<>();
        Map<String, BigDecimal> revenue = new LinkedHashMap<>();
        list.stream().filter(o -> o.getStatus() != OrderStatus.CANCELLED).flatMap(o -> o.getItems().stream())
                .forEach((OrderItem i) -> {
                    qty.computeIfAbsent(i.getItemName(), k -> new int[1])[0] += i.getQuantity();
                    revenue.merge(i.getItemName(), i.getLineTotal(), BigDecimal::add);
                });
        return qty.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue()[0], a.getValue()[0]))
                .limit(limit)
                .map(e -> new NamedTotal(e.getKey(), e.getValue()[0], revenue.get(e.getKey())))
                .toList();
    }

    private static Double pctChange(BigDecimal now, BigDecimal before) {
        if (before.signum() == 0) {
            return null;
        }
        return now.subtract(before).multiply(BigDecimal.valueOf(100)).divide(before, 1, RoundingMode.HALF_UP).doubleValue();
    }

    private static Double round1(OptionalDouble d) {
        return d.isPresent() ? Math.round(d.getAsDouble() * 10) / 10.0 : null;
    }

    // ------------------------------------------------------------------ dashboard

    @Transactional(readOnly = true)
    public Dashboard dashboard(LocalDate from, LocalDate to) {
        checkRange(from, to);
        List<CustomerOrder> list = ordersIn(from, to);
        Totals t = totals(list);
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        Totals previous = totals(ordersIn(from.minusDays(days), from.minusDays(1)));
        int completed = (int) list.stream().filter(o -> OrderStatus.FULFILLED.contains(o.getStatus())).count();
        int prevCompleted = (int) ordersIn(from.minusDays(days), from.minusDays(1)).stream()
                .filter(o -> OrderStatus.FULFILLED.contains(o.getStatus())).count();
        BigDecimal aov = t.orders() == 0 ? Money.ZERO
                : t.netSales().divide(BigDecimal.valueOf(t.orders()), 2, RoundingMode.HALF_UP);

        LocalDateTime now = LocalDateTime.now(clock);
        List<Reservation> upcoming = reservations.findByStatusInAndStartAtBetween(
                EnumSet.of(ReservationStatus.CONFIRMED), now, now.plusDays(7));
        List<Ingredient> low = ingredients.findAllByOrderByNameAsc().stream()
                .filter(Ingredient::isActive).filter(Ingredient::isLow).toList();
        int activeOrders = orders.findByStatusInOrderByPlacedAtAsc(OrderStatus.ACTIVE).size();

        List<Alert> alerts = new ArrayList<>();
        for (Ingredient i : low) {
            alerts.add(new Alert("warning", i.getName() + " low",
                    i.available().stripTrailingZeros().toPlainString() + " " + i.getUnit() + " left - reorder at "
                            + i.getLowStockThreshold().stripTrailingZeros().toPlainString() + " " + i.getUnit(),
                    "#/manager/inventory"));
        }
        for (ApprovalRequest a : approvals.findByStatusOrderByCreatedAtAsc(ApprovalRequest.Status.PENDING)) {
            alerts.add(new Alert("action", a.getType() == ApprovalRequest.Type.REFUND ? "Refund approval" : "Stock adjustment approval",
                    a.getSummary() + " - by " + a.getRequestedBy().getFullName(), "#/manager/approvals"));
        }
        long openTickets = tickets.countByStatusIn(EnumSet.of(SupportTicket.Status.OPEN));
        if (openTickets > 0) {
            alerts.add(new Alert("info", openTickets + " open support request(s)", "Customers are waiting for a reply",
                    "#/manager/support"));
        }
        long unassigned = orders.findByStatusInOrderByPlacedAtAsc(EnumSet.of(OrderStatus.READY)).stream()
                .filter(o -> o.getFulfilment() == FulfilmentType.DELIVERY && o.getRider() == null).count();
        if (unassigned > 0) {
            alerts.add(new Alert("action", unassigned + " delivery order(s) need a rider", "Ready and unassigned",
                    "#/staff/delivery"));
        }

        Map<Integer, BigDecimal> byHour = new TreeMap<>();
        list.stream().filter(o -> o.getStatus() != OrderStatus.CANCELLED).forEach(o ->
                byHour.merge(o.getPlacedAt().atZone(zone).getHour(), o.getSubtotal().subtract(o.getDiscount()), BigDecimal::add));
        List<NamedTotal> salesByHour = new ArrayList<>();
        for (int h = 11; h <= 22; h++) {
            salesByHour.add(new NamedTotal(h + "h", 0, byHour.getOrDefault(h, Money.ZERO)));
        }

        return new Dashboard(from, to, t.netSales(), pctChange(t.netSales(), previous.netSales()), completed,
                pctChange(BigDecimal.valueOf(completed), BigDecimal.valueOf(prevCompleted)), aov, activeOrders,
                upcoming.size(), upcoming.stream().mapToInt(Reservation::getPartySize).sum(), low.size(),
                alerts.size(), alerts, salesByHour, topItems(list, 5), clock.instant());
    }

    // ------------------------------------------------------------------ sales report

    @Transactional(readOnly = true)
    public SalesReport sales(LocalDate from, LocalDate to) {
        checkRange(from, to);
        List<CustomerOrder> list = ordersIn(from, to);
        Map<LocalDate, List<CustomerOrder>> byDay = list.stream()
                .collect(Collectors.groupingBy(o -> localDate(o.getPlacedAt()), TreeMap::new, Collectors.toList()));
        List<DayRow> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            days.add(new DayRow(d, totals(byDay.getOrDefault(d, List.of()))));
        }
        List<CustomerOrder> sold = list.stream().filter(o -> o.getStatus() != OrderStatus.CANCELLED).toList();
        List<NamedTotal> byFulfilment = new ArrayList<>();
        for (FulfilmentType f : FulfilmentType.values()) {
            List<CustomerOrder> sub = sold.stream().filter(o -> o.getFulfilment() == f).toList();
            byFulfilment.add(new NamedTotal(f.name(), sub.size(), totals(sub).netSales()));
        }
        Map<String, List<CustomerOrder>> byPay = sold.stream().collect(Collectors.groupingBy(o -> o.getPaymentStatus().name().equals("UNPAID")
                ? "UNPAID" : o.getPaymentMethod().name(), TreeMap::new, Collectors.toList()));
        List<NamedTotal> byPayment = byPay.entrySet().stream()
                .map(e -> new NamedTotal(e.getKey(), e.getValue().size(), totals(e.getValue()).totalCollected())).toList();
        int cancelled = (int) list.stream().filter(o -> o.getStatus() == OrderStatus.CANCELLED).count();
        return new SalesReport(from, to, totals(list), days, byFulfilment, byPayment, topItems(list, 10), cancelled,
                clock.instant());
    }

    public String salesCsv(SalesReport r) {
        StringBuilder sb = new StringBuilder();
        sb.append("Crave sales report,").append(r.from()).append(" to ").append(r.to()).append('\n');
        sb.append("Date,Orders,Gross sales,Discounts,Refunds,Net sales,Tax,Delivery fees,Total collected\n");
        for (DayRow d : r.days()) {
            appendRow(sb, d.date().toString(), d.totals());
        }
        appendRow(sb, "TOTAL", r.totals());
        sb.append('\n').append("Cancelled orders (excluded),").append(r.cancelledOrders()).append('\n');
        return sb.toString();
    }

    private static void appendRow(StringBuilder sb, String label, Totals t) {
        sb.append(label).append(',').append(t.orders()).append(',').append(t.grossSales()).append(',')
                .append(t.discounts()).append(',').append(t.refunds()).append(',').append(t.netSales()).append(',')
                .append(t.tax()).append(',').append(t.deliveryFees()).append(',').append(t.totalCollected()).append('\n');
    }

    // ------------------------------------------------------------------ analytics

    @Transactional(readOnly = true)
    public Analytics analytics(LocalDate from, LocalDate to) {
        checkRange(from, to);
        List<CustomerOrder> list = ordersIn(from, to);
        List<CustomerOrder> sold = list.stream().filter(o -> o.getStatus() != OrderStatus.CANCELLED).toList();

        Double prep = round1(sold.stream().filter(o -> o.getPrepStartedAt() != null && o.getReadyAt() != null)
                .mapToDouble(o -> Duration.between(o.getPrepStartedAt(), o.getReadyAt()).toSeconds() / 60.0).average());
        Double confirm = round1(sold.stream().filter(o -> o.getConfirmedAt() != null)
                .mapToDouble(o -> Duration.between(o.getPlacedAt(), o.getConfirmedAt()).toSeconds() / 60.0).average());
        Double completion = round1(sold.stream().filter(o -> o.getCompletedAt() != null)
                .mapToDouble(o -> Duration.between(o.getPlacedAt(), o.getCompletedAt()).toSeconds() / 60.0).average());

        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        List<TableSession> seatings = tableSessions.findBySeatedAtBetween(start, end);
        Double seated = round1(seatings.stream().filter(s -> s.getClearedAt() != null)
                .mapToDouble(s -> Duration.between(s.getSeatedAt(), s.getClearedAt()).toSeconds() / 60.0).average());
        long tableCount = Math.max(1, tables.findByActiveTrueOrderByIdAsc().size());
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        Double turns = seatings.isEmpty() ? 0.0 : Math.round(seatings.size() * 100.0 / tableCount / days) / 100.0;

        Map<Long, Long> perCustomer = sold.stream().filter(o -> o.getCustomer() != null)
                .collect(Collectors.groupingBy(o -> o.getCustomer().getId(), Collectors.counting()));
        int customers = perCustomer.size();
        int repeat = (int) perCustomer.values().stream().filter(c -> c >= 2).count();
        Double repeatRate = customers == 0 ? null : Math.round(repeat * 1000.0 / customers) / 10.0;

        List<Review> rs = reviews.findByCreatedAtBetween(start, end);
        Double avgRating = round1(rs.stream().mapToInt(Review::getRating).average());
        List<NamedTotal> distribution = new ArrayList<>();
        for (int stars = 5; stars >= 1; stars--) {
            final int s = stars;
            distribution.add(new NamedTotal(stars + " star", (int) rs.stream().filter(r -> r.getRating() == s).count(), null));
        }

        int[] hours = new int[24];
        int[] weekdays = new int[7];
        sold.forEach(o -> {
            ZonedDateTime z = o.getPlacedAt().atZone(zone);
            hours[z.getHour()]++;
            weekdays[z.getDayOfWeek().getValue() - 1]++;
        });
        List<NamedTotal> byHour = new ArrayList<>();
        for (int h = 10; h <= 23; h++) {
            byHour.add(new NamedTotal(String.format("%02d:00", h), hours[h], null));
        }
        List<NamedTotal> byWeekday = new ArrayList<>();
        for (DayOfWeek d : DayOfWeek.values()) {
            byWeekday.add(new NamedTotal(d.name().substring(0, 1) + d.name().substring(1, 3).toLowerCase(),
                    weekdays[d.getValue() - 1], null));
        }
        List<NamedTotal> mix = new ArrayList<>();
        for (FulfilmentType f : FulfilmentType.values()) {
            mix.add(new NamedTotal(f.name(), (int) sold.stream().filter(o -> o.getFulfilment() == f).count(), null));
        }
        return new Analytics(from, to, prep, confirm, completion, seatings.size(), seated, turns, customers, repeat,
                repeatRate, avgRating, rs.size(), distribution, byHour, byWeekday, mix,
                topItems(list, 8).stream().sorted(Comparator.comparingInt(NamedTotal::count).reversed()).toList(),
                clock.instant());
    }
}
