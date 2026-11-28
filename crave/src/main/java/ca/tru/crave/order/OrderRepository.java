package ca.tru.crave.order;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<CustomerOrder, Long> {

    Optional<CustomerOrder> findByIdempotencyKey(String key);

    Optional<CustomerOrder> findByOrderNumber(String orderNumber);

    Page<CustomerOrder> findByCustomerIdOrderByPlacedAtDesc(Long customerId, Pageable pageable);

    List<CustomerOrder> findByCustomerIdAndStatusInOrderByPlacedAtDesc(Long customerId, Collection<OrderStatus> statuses);

    List<CustomerOrder> findByStatusInOrderByPlacedAtAsc(Collection<OrderStatus> statuses);

    List<CustomerOrder> findByPlacedAtBetweenOrderByPlacedAtAsc(Instant from, Instant to);

    List<CustomerOrder> findByRiderIdAndStatusInOrderByPlacedAtAsc(Long riderId, Collection<OrderStatus> statuses);

    List<CustomerOrder> findByRiderIdAndCompletedAtAfterOrderByCompletedAtDesc(Long riderId, Instant after);

    long countByRiderIdAndStatusIn(Long riderId, Collection<OrderStatus> statuses);

    @Query("select o from CustomerOrder o where o.completedAt >= :from or o.cancelledAt >= :from order by o.placedAt desc")
    List<CustomerOrder> findFinishedSince(@Param("from") Instant from);
}
