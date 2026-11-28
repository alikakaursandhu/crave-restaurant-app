package ca.tru.crave.staff;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShiftRepository extends JpaRepository<Shift, Long> {

    List<Shift> findByShiftDateBetweenOrderByShiftDateAscStartTimeAsc(LocalDate from, LocalDate to);

    List<Shift> findByEmployeeIdAndShiftDate(Long employeeId, LocalDate date);

    List<Shift> findByEmployeeIdAndShiftDateGreaterThanEqualOrderByShiftDateAscStartTimeAsc(Long employeeId, LocalDate from);
}
