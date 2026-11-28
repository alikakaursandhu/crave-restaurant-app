package ca.tru.crave.staff;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TimeEntryRepository extends JpaRepository<TimeEntry, Long> {

    Optional<TimeEntry> findFirstByEmployeeIdAndClockOutIsNullOrderByClockInDesc(Long employeeId);

    boolean existsByEmployeeIdAndClockOutIsNull(Long employeeId);

    List<TimeEntry> findByClockInBetweenOrderByClockInDesc(Instant from, Instant to);

    List<TimeEntry> findTop10ByEmployeeIdOrderByClockInDesc(Long employeeId);
}
