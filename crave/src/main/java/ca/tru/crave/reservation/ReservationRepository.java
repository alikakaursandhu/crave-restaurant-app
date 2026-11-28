package ca.tru.crave.reservation;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    Optional<Reservation> findByIdempotencyKey(String key);

    boolean existsByReference(String reference);

    List<Reservation> findByStatusAndStartAtGreaterThanEqualOrderByStartAtAsc(ReservationStatus status, LocalDateTime from);

    List<Reservation> findByCustomerIdOrderByStartAtDesc(Long customerId);

    List<Reservation> findByStartAtBetweenOrderByStartAtAsc(LocalDateTime from, LocalDateTime to);

    List<Reservation> findByStatusInAndStartAtBetween(Collection<ReservationStatus> statuses, LocalDateTime from, LocalDateTime to);

    /** Blocking reservations whose window overlaps [start, end). */
    @Query("""
            select r from Reservation r
            where r.status in :statuses and r.startAt < :end and r.endAt > :start
            """)
    List<Reservation> findOverlapping(@Param("statuses") Collection<ReservationStatus> statuses,
                                      @Param("start") LocalDateTime start,
                                      @Param("end") LocalDateTime end);

    @Query("""
            select r from Reservation r
            where r.diningTable.id = :tableId and r.status in :statuses and r.startAt < :end and r.endAt > :start
            """)
    List<Reservation> findOverlappingForTable(@Param("tableId") Long tableId,
                                              @Param("statuses") Collection<ReservationStatus> statuses,
                                              @Param("start") LocalDateTime start,
                                              @Param("end") LocalDateTime end);
}
