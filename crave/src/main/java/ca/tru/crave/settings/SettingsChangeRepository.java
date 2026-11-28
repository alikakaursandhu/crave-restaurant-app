package ca.tru.crave.settings;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettingsChangeRepository extends JpaRepository<SettingsChange, Long> {

    List<SettingsChange> findTop50ByOrderByChangedAtDesc();
}
