package vn.chuyennghe.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import vn.chuyennghe.model.entity.EmploymentType;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.JobLevel;
import vn.chuyennghe.model.entity.JobStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface IJobRepository extends JpaRepository<Job, Long> {

    /**
     * Public visibility nhận ngày nghiệp vụ từ service để không phụ thuộc timezone của database.
     * không thể lọt ra public ngay cả trong khoảng thời gian trước khi scheduler chạy.
     *
     * Khóa bi quan theo row của Job để serialize các thao tác ảnh hưởng headcount
     * (apply, tạo offer, accept offer, đổi quantity). Cùng khóa này được dùng trên
     * các DB hỗ trợ row-level locking như H2/SQL Server/PostgreSQL/MySQL.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from Job j where j.id = :id")
    Optional<Job> findByIdForUpdate(@Param("id") Long id);

    /**
     * Job đã đủ người nhận (ACCEPTED >= quantity) nhưng dữ liệu chưa khớp: tin chưa CLOSED
     * hoặc vẫn còn hồ sơ đang xử lý. Chỉ là bước lọc; việc sửa thật chạy dưới khóa Job ở ApplicationService.
     */
    @Query("""
            select j.id from Job j
            where j.quantity > 0
              and (select count(a) from Application a
                   where a.job.id = j.id
                     and a.status = vn.chuyennghe.model.entity.ApplicationStatus.ACCEPTED) >= j.quantity
              and (j.status <> vn.chuyennghe.model.entity.JobStatus.CLOSED
                   or exists (select 1 from Application o
                              where o.job.id = j.id
                                and o.status not in (
                                    vn.chuyennghe.model.entity.ApplicationStatus.ACCEPTED,
                                    vn.chuyennghe.model.entity.ApplicationStatus.REJECTED,
                                    vn.chuyennghe.model.entity.ApplicationStatus.WITHDRAWN)))
            order by j.id asc
            """)
    List<Long> findIdsNeedingHeadcountReconciliation();

    @Query("""
            select j from Job j
            where j.id = :id and j.status = :status
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
            """)
    Optional<Job> findVisibleByIdAndStatus(@Param("id") Long id, @Param("status") JobStatus status,
                                           @Param("today") LocalDate today);

    @Query("""
            select j from Job j
            where j.status = vn.chuyennghe.model.entity.JobStatus.ACTIVE
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
              and (:q is null or lower(j.title) like lower(concat('%', :q, '%'))
                   or lower(j.company.name) like lower(concat('%', :q, '%'))
                   or lower(coalesce(j.tags, '')) like lower(concat('%', :q, '%'))
                   or lower(coalesce(j.industry, '')) like lower(concat('%', :q, '%'))
                   or lower(coalesce(j.description, '')) like lower(concat('%', :q, '%'))
                   or lower(coalesce(j.requirements, '')) like lower(concat('%', :q, '%')))
              and (:industry is null or j.industry = :industry)
              and (:location is null or j.location = :location)
              and (:type is null or j.employmentType = :type)
              and (:level is null or j.level = :level)
              and (:featured is null or j.featured = :featured)
              and (:bandMin is null or (
                    (j.salaryMin is not null or j.salaryMax is not null)
                    and (j.salaryMin is null or j.salaryMin <= :bandMax)
                    and (j.salaryMax is null or j.salaryMax >= :bandMin)
              ))
            """)
    Page<Job> search(@Param("q") String q,
                     @Param("industry") String industry,
                     @Param("location") String location,
                     @Param("type") EmploymentType type,
                     @Param("level") JobLevel level,
                     @Param("featured") Boolean featured,
                     @Param("bandMin") Integer bandMin,
                     @Param("bandMax") Integer bandMax,
                     @Param("today") LocalDate today,
                     Pageable pageable);

    @Query("""
            select j from Job j
            where j.status = vn.chuyennghe.model.entity.JobStatus.ACTIVE
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
              and (:q is null or lower(j.title) like lower(concat('%', :q, '%'))
                   or lower(j.company.name) like lower(concat('%', :q, '%'))
                   or lower(coalesce(j.tags, '')) like lower(concat('%', :q, '%'))
                   or lower(coalesce(j.industry, '')) like lower(concat('%', :q, '%'))
                   or lower(coalesce(j.description, '')) like lower(concat('%', :q, '%'))
                   or lower(coalesce(j.requirements, '')) like lower(concat('%', :q, '%')))
              and (:industry is null or j.industry = :industry)
              and (:location is null or j.location = :location)
              and (:type is null or j.employmentType = :type)
              and (:level is null or j.level = :level)
              and (:postedAfter is null or j.postedAt >= :postedAfter)
              and (:bandMin is null or (
                    j.negotiable = false
                    and (j.salaryMin is not null or j.salaryMax is not null)
                    and (j.salaryMax is null or j.salaryMax >= :bandMin)
                    and (j.salaryMin is null or j.salaryMin <= :bandMax)
                  ))
            order by
              case when :relevance = true and lower(j.title) like lower(concat('%', :q, '%')) then 6 else 0 end desc,
              case when :relevance = true and lower(coalesce(j.tags, '')) like lower(concat('%', :q, '%')) then 5 else 0 end desc,
              case when :relevance = true and lower(j.company.name) like lower(concat('%', :q, '%')) then 4 else 0 end desc,
              case when :relevance = true and lower(coalesce(j.industry, '')) like lower(concat('%', :q, '%')) then 3 else 0 end desc,
              case when :relevance = true and lower(coalesce(j.requirements, '')) like lower(concat('%', :q, '%')) then 2 else 0 end desc,
              case when :relevance = true and lower(coalesce(j.description, '')) like lower(concat('%', :q, '%')) then 1 else 0 end desc,
              case when :salarySort = true then case when j.negotiable = false then 0 else 1 end else 0 end asc,
              case when :salarySort = true then coalesce(j.salaryMax, j.salaryMin) else null end desc,
              j.postedAt desc, j.id desc
            """)
    Page<Job> searchV2(@Param("q") String q,
                       @Param("industry") String industry,
                       @Param("location") String location,
                       @Param("type") EmploymentType type,
                       @Param("level") JobLevel level,
                       @Param("postedAfter") java.time.LocalDateTime postedAfter,
                       @Param("bandMin") Integer bandMin,
                       @Param("bandMax") Integer bandMax,
                       @Param("relevance") boolean relevance,
                       @Param("salarySort") boolean salarySort,
                       @Param("today") LocalDate today,
                       Pageable pageable);

    List<Job> findByStatusOrderByPostedAtAsc(JobStatus status);

    Page<Job> findByStatusOrderByPostedAtAsc(JobStatus status, Pageable pageable);
    Page<Job> findByStatusOrderByPostedAtDesc(JobStatus status, Pageable pageable);

    @Query("""
            select j from Job j
            where j.status = vn.chuyennghe.model.entity.JobStatus.ACTIVE
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
            order by j.postedAt desc
            """)
    Page<Job> findPublicActiveForAdmin(@Param("today") LocalDate today, Pageable pageable);

    List<Job> findByCreatedById(Long createdById);

    @EntityGraph(attributePaths = {"company", "createdBy"})
    Page<Job> findByCreatedByIdOrderByPostedAtDesc(Long createdById, Pageable pageable);

    List<Job> findByCompanyIdOrderByPostedAtDesc(Long companyId);

    @EntityGraph(attributePaths = {"company", "createdBy"})
    Page<Job> findByCompanyIdOrderByPostedAtDesc(Long companyId, Pageable pageable);

    @Query("""
            select j from Job j
            where j.status = :status
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
            order by j.postedAt desc
            """)
    List<Job> findLatestVisible(@Param("status") JobStatus status, @Param("today") LocalDate today, Pageable pageable);

    @Query("""
            select j from Job j
            where j.status = :status and j.featured = true
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
            order by j.postedAt desc
            """)
    List<Job> findFeaturedVisible(@Param("status") JobStatus status, @Param("today") LocalDate today, Pageable pageable);

    @Query("""
            select j from Job j
            where j.status = :status and j.industry = :industry and j.id <> :id
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
            order by j.postedAt desc
            """)
    List<Job> findSimilarVisible(@Param("status") JobStatus status,
                                 @Param("industry") String industry,
                                 @Param("id") Long id,
                                 @Param("today") LocalDate today,
                                 Pageable pageable);

    @Query("""
            select j from Job j
            where j.company.id = :companyId and j.status = :status
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
            order by j.postedAt desc
            """)
    List<Job> findVisibleByCompanyAndStatus(@Param("companyId") Long companyId, @Param("status") JobStatus status,
                                            @Param("today") LocalDate today);

    long countByStatus(JobStatus status);

    List<Job> findByStatusInAndDeadlineBefore(List<JobStatus> statuses, LocalDate deadline);

    @Query("""
            select count(j) from Job j
            where j.status = vn.chuyennghe.model.entity.JobStatus.ACTIVE
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
            """)
    long countPublicActive(@Param("today") LocalDate today);

    long countByCompanyId(Long companyId);

    long countByCompanyIdAndStatus(Long companyId, JobStatus status);

    @Query("select coalesce(sum(j.views), 0) from Job j where j.company.id = :companyId")
    long sumViewsByCompanyId(@Param("companyId") Long companyId);

    List<Job> findTop3ByCompanyIdOrderByPostedAtDesc(Long companyId);

    @Query("""
            select count(j) from Job j
            where j.company.id = :companyId
              and j.status = :status
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
            """)
    long countVisibleByCompanyIdAndStatus(@Param("companyId") Long companyId,
                                          @Param("status") JobStatus status,
                                          @Param("today") LocalDate today);

    @Query("""
            select j.company.id, count(j) from Job j
            where j.status = vn.chuyennghe.model.entity.JobStatus.ACTIVE
              and j.company.verified = true
              and j.createdBy is not null
              and j.createdBy.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and j.createdBy.emailVerified = true
              and j.createdBy.company.id = j.company.id
              and (j.deadline is null or j.deadline >= :today)
            group by j.company.id
            """)
    List<Object[]> countVisibleGroupedByCompany(@Param("today") LocalDate today);

    /** ACTIVE/PENDING đã quá hạn đều không còn hợp lệ để tiếp tục nhận/duyệt hồ sơ. */
    @Modifying
    @Query("""
            update Job j set j.status = vn.chuyennghe.model.entity.JobStatus.EXPIRED, j.version = j.version + 1
            where j.status in (vn.chuyennghe.model.entity.JobStatus.ACTIVE,
                                vn.chuyennghe.model.entity.JobStatus.PENDING_APPROVAL)
              and j.deadline is not null and j.deadline < :today
            """)
    int expireOverdue(@Param("today") LocalDate today);

    @Modifying
    @Query("update Job j set j.views = j.views + 1 where j.id = :id")
    int incrementViews(@Param("id") Long id);
}
