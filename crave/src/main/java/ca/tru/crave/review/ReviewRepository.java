package ca.tru.crave.review;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    boolean existsByOrderId(Long orderId);

    Page<Review> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<Review> findByCreatedAtBetween(Instant from, Instant to);

    @Query("select avg(r.rating) from Review r")
    Double averageRating();
}
