package vn.chuyennghe.repository;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;
import vn.chuyennghe.model.entity.CandidateEvaluation;
import vn.chuyennghe.model.entity.EvaluationRecommendation;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

public interface ICandidateEvaluationRepository extends JpaRepository<CandidateEvaluation, Long> {
    @EntityGraph(attributePaths = {"application", "application.candidate", "application.job", "application.job.company", "interview"})
    Page<CandidateEvaluation> findByEvaluatorIdOrderByUpdatedAtDesc(Long evaluatorId, Pageable pageable);
    Optional<CandidateEvaluation> findByApplicationIdAndEvaluatorId(Long applicationId, Long evaluatorId);
    Optional<CandidateEvaluation> findByInterviewIdAndEvaluatorId(Long interviewId, Long evaluatorId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CandidateEvaluation e where e.interview.id = :interviewId and e.evaluator.id = :evaluatorId")
    Optional<CandidateEvaluation> findByInterviewIdAndEvaluatorIdForUpdate(@Param("interviewId") Long interviewId,
                                                                             @Param("evaluatorId") Long evaluatorId);
    long countByInterviewId(Long interviewId);
    long countByInterviewIdAndRecommendation(Long interviewId, EvaluationRecommendation recommendation);

    long countByInterviewIdAndEvaluatorIdAndRecommendation(Long interviewId, Long evaluatorId, EvaluationRecommendation recommendation);

    @EntityGraph(attributePaths = {"evaluator", "interview"})
    List<CandidateEvaluation> findByApplicationIdOrderByUpdatedAtDesc(Long applicationId);

    @EntityGraph(attributePaths = {"evaluator", "interview"})
    List<CandidateEvaluation> findByApplicationIdAndEvaluatorIdOrderByUpdatedAtDesc(Long applicationId, Long evaluatorId);

    @EntityGraph(attributePaths = {"evaluator", "interview"})
    List<CandidateEvaluation> findByInterviewIdOrderByUpdatedAtDesc(Long interviewId);

    @EntityGraph(attributePaths = {"evaluator", "interview"})
    List<CandidateEvaluation> findByInterviewIdAndEvaluatorIdOrderByUpdatedAtDesc(Long interviewId, Long evaluatorId);

    @EntityGraph(attributePaths = {"interview"})
    @Query("""
        select e from CandidateEvaluation e
        where e.application.id in :applicationIds
        order by e.application.id asc, e.updatedAt desc, e.id desc
        """)
    List<CandidateEvaluation> findForApplications(@Param("applicationIds") Collection<Long> applicationIds);

    @EntityGraph(attributePaths = {"interview"})
    @Query("""
        select e from CandidateEvaluation e
        where e.application.id in :applicationIds
          and e.evaluator.id = :evaluatorId
        order by e.application.id asc, e.updatedAt desc, e.id desc
        """)
    List<CandidateEvaluation> findForApplicationsByEvaluator(@Param("applicationIds") Collection<Long> applicationIds,
                                                               @Param("evaluatorId") Long evaluatorId);

    @Query("select e.interview.id from CandidateEvaluation e where e.evaluator.id = :evaluatorId and e.interview.id in :interviewIds")
    List<Long> findEvaluatedInterviewIds(@Param("evaluatorId") Long evaluatorId,
                                         @Param("interviewIds") Collection<Long> interviewIds);
}
