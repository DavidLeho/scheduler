package com.pufi.scheduler.planning;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanningTeamRepository extends JpaRepository<PlanningTeam, Long> {
    List<PlanningTeam> findAllByOrderByNameAsc();
    boolean existsByNameIgnoreCase(String name);
}
