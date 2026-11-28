package ca.tru.crave.order;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    @Query("""
            select oi.menuItemId from CustomerOrder o join o.items oi
            where o.placedAt >= :since and o.status <> ca.tru.crave.order.OrderStatus.CANCELLED
              and oi.menuItemId is not null
            group by oi.menuItemId
            order by sum(oi.quantity) desc
            """)
    List<Long> topSellingMenuItemIds(@Param("since") Instant since, Pageable pageable);
}
