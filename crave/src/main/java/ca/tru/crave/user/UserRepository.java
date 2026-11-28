package ca.tru.crave.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    long countByRoleAndActiveTrue(Role role);

    List<User> findByRoleAndActiveTrue(Role role);

    List<User> findByRoleInOrderByFullNameAsc(Collection<Role> roles);
}
