package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.chuyennghe.model.entity.PasswordResetToken;
import vn.chuyennghe.model.entity.User;

import java.util.Optional;
import java.util.List;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface IPasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {
    Optional<PasswordResetToken> findByToken(String token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from PasswordResetToken t where t.token = :token")
    Optional<PasswordResetToken> findByTokenForUpdate(@Param("token") String token);
    List<PasswordResetToken> findByUser(User user);
    void deleteByUser(User user);
}
