package ca.tru.crave.reservation;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestaurantTableRepository extends JpaRepository<RestaurantTable, Long> {

    Optional<RestaurantTable> findByLabelIgnoreCase(String label);

    List<RestaurantTable> findByActiveTrueOrderByIdAsc();

    /**
     * Locks every candidate table while a booking is checked and saved, so two simultaneous
     * bookings can never both take the same table and time (NFR 3).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RestaurantTable t where t.active = true and t.capacity >= :party order by t.capacity asc, t.id asc")
    List<RestaurantTable> lockCandidates(@Param("party") int partySize);
}
