package com.pufi.scheduler;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AssignmentRepository extends JpaRepository<Assignment, Long> {

    Optional<Assignment> findByEmployeeAndAssignmentDateAndAssignmentLayer(
            Employee employee,
            String assignmentDate,
            String assignmentLayer
    );

    List<Assignment> findByEmployee(Employee employee);

    List<Assignment> findByEmployeeAndAssignmentDateInOrderByAssignmentDateAscAssignmentLayerAsc(
            Employee employee, List<String> dates
    );

    List<Assignment> findByShiftType(ShiftType shiftType);

    List<Assignment> findByAssignmentDateIn(List<String> dates);

    @Modifying
    @Query("delete from Assignment assignment where assignment.assignmentDate in :dates")
    int deleteForDates(@Param("dates") List<String> dates);
}
