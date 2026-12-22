package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.chuyennghe.model.entity.SavedJob;
import vn.chuyennghe.model.entity.User;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;

public interface ISavedJobRepository extends JpaRepository<SavedJob, Long> {

    @EntityGraph(attributePaths = {"job", "job.company", "job.createdBy", "job.createdBy.company"})
    List<SavedJob> findByUserOrderBySavedAtDesc(User user);

    Optional<SavedJob> findByUserIdAndJobId(Long userId, Long jobId);

    boolean existsByUserIdAndJobId(Long userId, Long jobId);

    long countByUser(User user);

    long deleteByUserIdAndJobId(Long userId, Long jobId);

    long deleteByJobId(Long jobId);
}
