package ca.tru.crave.support;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FaqRepository extends JpaRepository<FaqEntry, Long> {

    @Query("""
            select f from FaqEntry f
            where :q is null or lower(f.question) like :q or lower(f.answer) like :q or lower(f.category) like :q
            order by f.sortOrder, f.id
            """)
    List<FaqEntry> search(@Param("q") String q);
}
