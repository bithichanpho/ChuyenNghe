package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.query.Param;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.ApplicationStatusHistory;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface IApplicationStatusHistoryRepository extends JpaRepository<ApplicationStatusHistory, Long> {
    @EntityGraph(attributePaths = "actor")
    @Query("""
        select h from ApplicationStatusHistory h
        where h.application.id in :applicationIds
        order by h.application.id asc, h.eventTime desc, h.id desc
        """)
    List<ApplicationStatusHistory> findForApplicationsNewestFirst(
            @Param("applicationIds") Collection<Long> applicationIds);

    boolean existsByApplicationId(Long applicationId);

    @Query("select count(distinct h.application.id) from ApplicationStatusHistory h " +
           "where h.application.job.company.id = :companyId and h.toStatus = :status " +
           "and (h.note is null or h.note not like 'LEGACY_BACKFILL%')")
    long countApplicationsReached(@Param("companyId") Long companyId, @Param("status") ApplicationStatus status);

    @Query("select count(distinct h.application.id) from ApplicationStatusHistory h " +
           "where h.application.job.company.id = :companyId and h.toStatus = :status " +
           "and h.eventTime >= :from and h.eventTime < :to " +
           "and (h.note is null or h.note not like 'LEGACY_BACKFILL%')")
    long countApplicationsReachedBetween(@Param("companyId") Long companyId,
                                         @Param("status") ApplicationStatus status,
                                         @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
