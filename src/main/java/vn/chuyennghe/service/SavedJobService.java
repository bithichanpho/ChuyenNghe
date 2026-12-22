package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.SavedJob;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.ISavedJobRepository;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Nghiệp vụ "việc làm đã lưu" của ứng viên.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SavedJobService {

    private final ISavedJobRepository savedJobRepository;
    private final Clock clock;

    /** Bật/tắt lưu tin; trả về trạng thái sau khi đổi (true = đang lưu). */
    @Transactional
    public boolean toggle(User user, Job job) {
        if (savedJobRepository.existsByUserIdAndJobId(user.getId(), job.getId())) {
            savedJobRepository.deleteByUserIdAndJobId(user.getId(), job.getId());
            return false;
        }
        SavedJob savedJob = new SavedJob(user, job);
        savedJob.setSavedAt(LocalDateTime.now(clock));
        savedJobRepository.save(savedJob);
        return true;
    }

    /** Bỏ lưu theo id, không phụ thuộc trạng thái tin (tin đã đóng/hết hạn vẫn bỏ lưu được). */
    @Transactional
    public void unsave(User user, Long jobId) {
        savedJobRepository.deleteByUserIdAndJobId(user.getId(), jobId);
    }

    public List<SavedJob> listOf(User user) {
        return savedJobRepository.findByUserOrderBySavedAtDesc(user);
    }

    public boolean isSaved(Long userId, Long jobId) {
        return savedJobRepository.existsByUserIdAndJobId(userId, jobId);
    }

    public long countOf(User user) {
        return savedJobRepository.countByUser(user);
    }
}
