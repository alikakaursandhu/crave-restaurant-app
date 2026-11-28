package ca.tru.crave.menu;

import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {

    @Query("""
            select m from MenuItem m
            where m.status in :statuses
              and (:categoryId is null or m.category.id = :categoryId)
              and (:q is null or lower(m.name) like :q or lower(m.description) like :q)
            order by m.category.sortOrder, m.sortOrder, m.name
            """)
    Page<MenuItem> search(@Param("statuses") Collection<MenuItemStatus> statuses,
                          @Param("categoryId") Long categoryId,
                          @Param("q") String q,
                          Pageable pageable);

    List<MenuItem> findByStatusOrderByNameAsc(MenuItemStatus status);

    long countByCategoryId(Long categoryId);
}
