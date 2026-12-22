package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.Interview;
import vn.chuyennghe.model.entity.InterviewStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Collection;

public interface IInterviewRepository extends JpaRepository<Interview, Long> {
    @EntityGraph(attributePaths = {"application", "application.candidate", "application.job", "application.job.company"})
    Page<Interview> findByInterviewerUserIdOrderByScheduledAtDesc(Long interviewerUserId, Pageable pageable);
    @Query("""
        select i from Interview i
        left join fetch i.interviewerUser
        where i.application = :application
        order by i.roundNumber asc, i.scheduledAt asc
        """)
    List<Interview> findByApplicationOrderByRoundNumberAscScheduledAtAsc(
            @Param("application") Application application);

    @Query("""
        select i from Interview i
        left join fetch i.interviewerUser
        where i.application.id = :applicationId
          and i.interviewerUser.id = :interviewerUserId
        order by i.roundNumber asc, i.scheduledAt asc
        """)
    List<Interview> findByApplicationIdAndInterviewerUserIdOrderByRoundNumberAscScheduledAtAsc(
            @Param("applicationId") Long applicationId,
            @Param("interviewerUserId") Long interviewerUserId);

    Optional<Interview> findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(Application application);

    @Query("""
        select i from Interview i
        join fetch i.application a
        left join fetch i.interviewerUser
        where a.id in :applicationIds
        order by i.application.id asc, i.roundNumber desc, i.scheduledAt desc, i.id desc
        """)
    List<Interview> findForApplicationsLatestFirst(@Param("applicationIds") Collection<Long> applicationIds);
    @Query("select i.id from Interview i where i.status in :statuses and i.scheduledAt between :fromTime and :toTime order by i.scheduledAt asc, i.id asc")
    List<Long> findIdsByStatusInAndScheduledAtBetween(
            @Param("statuses") Collection<InterviewStatus> statuses,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);

    @Query("select i.id from Interview i where i.status in :statuses and i.scheduledAt < :time order by i.scheduledAt asc, i.id asc")
    List<Long> findIdsByStatusInAndScheduledAtBefore(
            @Param("statuses") Collection<InterviewStatus> statuses,
            @Param("time") LocalDateTime time);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Interview i where i.id = :id")
    Optional<Interview> findByIdForUpdate(@Param("id") Long id);

    boolean existsByApplicationIdAndInterviewerUserId(Long applicationId, Long interviewerUserId);

    List<Interview> findByInterviewerUserIdAndStatusInOrderByScheduledAtAsc(Long interviewerUserId, Collection<InterviewStatus> statuses);

    @Query("""
        select i from Interview i
        join fetch i.application a
        join fetch a.candidate
        join fetch a.job
        where i.interviewerUser.id = :interviewerUserId
        order by i.scheduledAt asc, i.id asc
        """)
    List<Interview> findWorkspaceByInterviewerUserId(@Param("interviewerUserId") Long interviewerUserId);

    @Query("""
        select i from Interview i
        where i.interviewerUser.id = :interviewerUserId
          and i.status in :statuses
          and i.scheduledAt between :fromTime and :toTime
        order by i.scheduledAt asc, i.id asc
        """)
    List<Interview> findPotentialConflicts(
            @Param("interviewerUserId") Long interviewerUserId,
            @Param("statuses") Collection<InterviewStatus> statuses,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);

    @Query("""
        select i from Interview i
        where i.application.candidate.id = :candidateId
          and i.status in :statuses
          and i.scheduledAt between :fromTime and :toTime
        order by i.scheduledAt asc, i.id asc
        """)
    List<Interview> findPotentialCandidateConflicts(
            @Param("candidateId") Long candidateId,
            @Param("statuses") Collection<InterviewStatus> statuses,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime);
}
