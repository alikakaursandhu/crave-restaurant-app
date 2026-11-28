package ca.tru.crave.reservation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TableSessionRepository extends JpaRepository<TableSession, Long> {

    Optional<TableSession> findFirstByDiningTableIdAndClearedAtIsNullOrderBySeatedAtDesc(Long tableId);

    List<TableSession> findBySeatedAtBetween(Instant from, Instant to);
}
