package ca.tru.crave.support;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketRepository extends JpaRepository<SupportTicket, Long> {

    List<SupportTicket> findByCustomerIdOrderByUpdatedAtDesc(Long customerId);

    List<SupportTicket> findByStatusInOrderByUpdatedAtDesc(Collection<SupportTicket.Status> statuses);

    boolean existsByTrackingNumber(String trackingNumber);

    long countByStatusIn(Collection<SupportTicket.Status> statuses);
}
