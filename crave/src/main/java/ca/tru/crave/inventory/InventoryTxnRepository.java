package ca.tru.crave.inventory;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryTxnRepository extends JpaRepository<InventoryTxn, Long> {

    List<InventoryTxn> findByOrderByCreatedAtDesc(Pageable pageable);

    List<InventoryTxn> findByIngredientIdOrderByCreatedAtDesc(Long ingredientId, Pageable pageable);
}
