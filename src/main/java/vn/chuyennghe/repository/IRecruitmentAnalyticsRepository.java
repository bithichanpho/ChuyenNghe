package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.chuyennghe.model.entity.Application;

import java.time.LocalDateTime;
import java.util.List;

/** Các phép tổng hợp phục vụ dashboard ATS, thực hiện trực tiếp trên DB. */
public interface IRecruitmentAnalyticsRepository extends JpaRepository<Application, Long> {

    @Query("""
            select a.status as status, count(a.id) as total
            from Application a
            where a.job.company.id = :companyId
            group by a.status
            """)
    List<ApplicationStatusAnalyticsRow> countApplicationsByStatus(@Param("companyId") Long companyId);

    @Query("""
            select j.id as jobId, j.title as title, j.views as views,
                   count(a.id) as applications,
                   coalesce(sum(case when a.status = vn.chuyennghe.model.entity.ApplicationStatus.ACCEPTED then 1 else 0 end), 0) as accepted,
                   j.quantity as quantity
            from Job j
            left join Application a on a.job.id = j.id
            where j.company.id = :companyId
            group by j.id, j.title, j.views, j.quantity, j.postedAt
            order by count(a.id) desc, j.views desc, j.postedAt desc
            """)
    List<JobAnalyticsRow> jobMetrics(@Param("companyId") Long companyId, org.springframework.data.domain.Pageable pageable);

    @Query("select count(a.id) from Application a where a.job.company.id = :companyId and a.appliedAt >= :from and a.appliedAt < :to")
    long countApplicationsBetween(@Param("companyId") Long companyId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("select count(a.id) from Application a where a.job.company.id = :companyId and a.appliedAt >= :from and a.appliedAt < :to and a.status = vn.chuyennghe.model.entity.ApplicationStatus.INTERVIEW")
    long countInterviewApplicationsBetween(@Param("companyId") Long companyId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("select count(a.id) from Application a where a.job.company.id = :companyId and a.appliedAt >= :from and a.appliedAt < :to and a.status = vn.chuyennghe.model.entity.ApplicationStatus.ACCEPTED")
    long countAcceptedApplicationsBetween(@Param("companyId") Long companyId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);


    @Query("""
            select count(distinct a.id)
            from Application a
            left join a.offer o
            where a.job.company.id = :companyId
              and a.status = vn.chuyennghe.model.entity.ApplicationStatus.WITHDRAWN
              and (o.id is null or o.status <> vn.chuyennghe.model.entity.OfferStatus.DECLINED)
            """)
    long countWithdrawnApplicationsExcludingOfferDeclined(@Param("companyId") Long companyId);

    @Query("""
            select count(distinct a.id)
            from Application a
            join a.offer o
            where a.job.company.id = :companyId
              and a.status = vn.chuyennghe.model.entity.ApplicationStatus.WITHDRAWN
              and o.status = vn.chuyennghe.model.entity.OfferStatus.DECLINED
            """)
    long countOfferDeclinedApplications(@Param("companyId") Long companyId);

    @Query("""
            select count(distinct a.id)
            from Application a
            join a.offer o
            where a.job.company.id = :companyId
              and a.status = vn.chuyennghe.model.entity.ApplicationStatus.WITHDRAWN
              and o.status = vn.chuyennghe.model.entity.OfferStatus.DECLINED
              and o.updatedAt >= :from and o.updatedAt < :to
            """)
    long countOfferDeclinedBetween(@Param("companyId") Long companyId,
                                   @Param("from") LocalDateTime from,
                                   @Param("to") LocalDateTime to);

    @Query("select coalesce(sum(j.views), 0) from Job j where j.company.id = :companyId")
    long sumViews(@Param("companyId") Long companyId);
}
