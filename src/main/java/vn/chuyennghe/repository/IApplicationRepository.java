package vn.chuyennghe.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.User;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IApplicationRepository extends JpaRepository<Application, Long> {

    /**
     * Không fetch events + interviews cùng lúc: cả hai đều là List bag và có thể
     * gây MultipleBagFetchException. Hai collection được lazy + batch-fetch.
     */
    @EntityGraph(attributePaths = {"job", "job.company", "job.createdBy", "job.createdBy.company", "offer"})
    Page<Application> findByCandidateOrderByAppliedAtDesc(User candidate, Pageable pageable);

    @EntityGraph(attributePaths = {"job", "job.company", "job.createdBy", "job.createdBy.company", "offer"})
    Page<Application> findByCandidateAndStatusOrderByAppliedAtDesc(User candidate, ApplicationStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"job", "job.company", "job.createdBy", "job.createdBy.company", "offer"})
    List<Application> findTop5ByCandidateOrderByAppliedAtDesc(User candidate);

    @EntityGraph(attributePaths = {"job", "candidate", "offer"})
    List<Application> findByJobCompanyIdOrderByAppliedAtDesc(Long companyId);

    @EntityGraph(attributePaths = {"job", "candidate", "offer"})
    Optional<Application> findById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Application a where a.id = :id")
    Optional<Application> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"job", "job.company", "candidate", "offer"})
    @Query("select a from Application a where a.candidate.id = :candidateId and a.status in :statuses order by a.appliedAt asc, a.id asc")
    List<Application> findOpenByCandidateId(@Param("candidateId") Long candidateId,
                                             @Param("statuses") Collection<ApplicationStatus> statuses);

    List<Application> findByJobIdOrderByAppliedAtDesc(Long jobId);
    long countByCandidate(User candidate);
    long countByCandidateAndStatus(User candidate, ApplicationStatus status);
    long countByJobCompanyId(Long companyId);
    long countByJobId(Long jobId);
    long countByJobIdAndStatus(Long jobId, ApplicationStatus status);
    List<Application> findByJobIdOrderByAppliedAtAsc(Long jobId);

    @Query("select count(a) from Application a where a.job.company.id = :companyId")
    long countByCompanyId(@Param("companyId") Long companyId);

    @Query("select count(a) from Application a where a.job.company.id = :companyId and a.status in :statuses")
    long countByCompanyIdAndStatusIn(@Param("companyId") Long companyId,
                                     @Param("statuses") java.util.Collection<ApplicationStatus> statuses);

    @EntityGraph(attributePaths = {"job", "candidate", "offer"})
    List<Application> findTop5ByJobCompanyIdOrderByAppliedAtDesc(Long companyId);

    @EntityGraph(attributePaths = {"job", "candidate", "offer"})
    @Query("""
        select a from Application a
        join a.job j
        where j.company.id = :companyId
          and exists (select i.id from Interview i
                      where i.application.id = a.id and i.interviewerUser.id = :interviewerId)
        order by a.appliedAt desc
        """)
    List<Application> findTop5AssignedToInterviewer(@Param("companyId") Long companyId,
                                                    @Param("interviewerId") Long interviewerId,
                                                    org.springframework.data.domain.Pageable pageable);

    @Query("""
        select count(distinct a.id) from Application a
        where a.job.company.id = :companyId
          and exists (select i.id from Interview i
                      where i.application.id = a.id and i.interviewerUser.id = :interviewerId)
        """)
    long countAssignedToInterviewer(@Param("companyId") Long companyId, @Param("interviewerId") Long interviewerId);

    @Query("""
        select count(distinct a.id) from Application a
        where a.job.company.id = :companyId
          and a.status in :statuses
          and exists (select i.id from Interview i
                      where i.application.id = a.id and i.interviewerUser.id = :interviewerId)
        """)
    long countAssignedToInterviewerAndStatusIn(@Param("companyId") Long companyId,
                                                @Param("interviewerId") Long interviewerId,
                                                @Param("statuses") java.util.Collection<ApplicationStatus> statuses);

    long countByStatus(ApplicationStatus status);
    /**
     * Lần nộp gần nhất của ứng viên cho một tin; có thể có nhiều attempt sau khi
     * các application cũ đã kết thúc (REJECTED/WITHDRAWN/OFFER_DECLINED).
     */
    Optional<Application> findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(Long jobId, Long candidateId);

    /** Có application đang chạy cho cùng job/candidate hay không. */
    boolean existsByJobIdAndCandidateIdAndStatusIn(Long jobId, Long candidateId, Collection<ApplicationStatus> statuses);

    List<Application> findByJobIdAndCandidateIdOrderByAppliedAtDesc(Long jobId, Long candidateId);

    @Query("select a.job.id from Application a where a.id = :applicationId")
    Optional<Long> findJobIdByApplicationId(@Param("applicationId") Long applicationId);

    @Query("""
        select a from Application a
        join a.job j
        join j.company c
        join a.candidate cand
        where c.id = :companyId
          and (:jobId is null or j.id = :jobId)
          and (:interviewerId is null or exists (select i.id from Interview i where i.application.id = a.id and i.interviewerUser.id = :interviewerId))
          and (:status is null or a.status = :status)
          and (:keyword is null or :keyword = ''
               or lower(coalesce(a.snapshotName, cand.fullName)) like lower(concat('%', :keyword, '%'))
               or lower(cand.email) like lower(concat('%', :keyword, '%'))
               or lower(coalesce(a.snapshotTitle, '')) like lower(concat('%', :keyword, '%'))
               or (a.snapshotTitle is null and exists (select cpTitle.id from CandidateProfile cpTitle where cpTitle.user.id = cand.id
                   and lower(coalesce(cpTitle.title, '')) like lower(concat('%', :keyword, '%')))))
          and (:skill is null or :skill = ''
               or lower(coalesce(a.snapshotSkills, '')) like lower(concat('%', :skill, '%'))
               or (a.snapshotSkills is null and exists (select cpSkill.id from CandidateProfile cpSkill where cpSkill.user.id = cand.id
                   and lower(coalesce(cpSkill.skills, '')) like lower(concat('%', :skill, '%')))))
          and (:education is null or :education = ''
               or lower(coalesce(a.snapshotEducation, '')) like lower(concat('%', :education, '%'))
               or (a.snapshotEducation is null and exists (select cpEdu.id from CandidateProfile cpEdu where cpEdu.user.id = cand.id
                   and lower(coalesce(cpEdu.education, '')) like lower(concat('%', :education, '%')))))
          and (:minExperienceYears is null
               or a.snapshotExperienceYears >= :minExperienceYears
               or (a.snapshotExperienceYears is null and exists (select cpMin.id from CandidateProfile cpMin where cpMin.user.id = cand.id
                   and cpMin.experienceYears >= :minExperienceYears)))
          and (:maxExperienceYears is null
               or a.snapshotExperienceYears <= :maxExperienceYears
               or (a.snapshotExperienceYears is null and exists (select cpMax.id from CandidateProfile cpMax where cpMax.user.id = cand.id
                   and cpMax.experienceYears <= :maxExperienceYears)))
          and (:shortlisted is null or a.shortlisted = :shortlisted)
          and (:favorite is null or a.favorite = :favorite)
          and (:talentPool is null
               or (:talentPool = true and exists (select tp.id from CompanyTalentPoolEntry tp where tp.company.id = :companyId and tp.candidate.id = cand.id))
               or (:talentPool = false and not exists (select tp2.id from CompanyTalentPoolEntry tp2 where tp2.company.id = :companyId and tp2.candidate.id = cand.id)))
        order by a.appliedAt desc
        """)
    @EntityGraph(attributePaths = {"job", "job.company", "candidate", "offer"})
    Page<Application> searchCompanyApplications(
            @Param("companyId") Long companyId,
            @Param("interviewerId") Long interviewerId,
            @Param("jobId") Long jobId,
            @Param("status") ApplicationStatus status,
            @Param("keyword") String keyword,
            @Param("skill") String skill,
            @Param("education") String education,
            @Param("minExperienceYears") Integer minExperienceYears,
            @Param("maxExperienceYears") Integer maxExperienceYears,
            @Param("shortlisted") Boolean shortlisted,
            @Param("favorite") Boolean favorite,
            @Param("talentPool") Boolean talentPool,
            Pageable pageable);
}
