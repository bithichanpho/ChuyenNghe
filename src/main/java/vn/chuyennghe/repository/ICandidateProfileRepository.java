package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.chuyennghe.model.entity.CandidateProfile;
import vn.chuyennghe.model.entity.User;

import java.util.Optional;

/**
 * Truy vấn hồ sơ / CV ứng viên.
 */
public interface ICandidateProfileRepository extends JpaRepository<CandidateProfile, Long> {

    Optional<CandidateProfile> findByUser(User user);

    Optional<CandidateProfile> findByUserId(Long userId);
}
