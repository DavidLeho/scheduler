package com.pufi.scheduler.planning;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface TeamRuleProfileRepository extends JpaRepository<TeamRuleProfile, Long> {
    List<TeamRuleProfile> findAllByOrderByTeamNameAscNameAsc();
    boolean existsByTeamIdAndNameIgnoreCase(Long teamId, String name);
    boolean existsByTeamIdAndNameIgnoreCaseAndIdNot(Long teamId, String name, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from TeamRuleProfile p where p.id = :id")
    Optional<TeamRuleProfile> findForUpdate(Long id);
}
