package ca.tru.crave.approval;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalRepository extends JpaRepository<ApprovalRequest, Long> {

    List<ApprovalRequest> findByStatusOrderByCreatedAtAsc(ApprovalRequest.Status status);

    List<ApprovalRequest> findTop30ByStatusNotOrderByDecidedAtDesc(ApprovalRequest.Status status);

    long countByStatus(ApprovalRequest.Status status);
}
