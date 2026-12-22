package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.chuyennghe.model.entity.Notification;
import vn.chuyennghe.model.entity.User;

import java.util.List;
import java.time.LocalDateTime;

public interface INotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findTop20ByRecipientOrderByCreatedAtDesc(User recipient);

    List<Notification> findByRecipientOrderByCreatedAtDesc(User recipient);
    long countByRecipientAndReadAtIsNull(User recipient);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Notification n set n.readAt = :readAt where n.recipient.id = :recipientId and n.readAt is null")
    int markAllRead(@Param("recipientId") Long recipientId, @Param("readAt") LocalDateTime readAt);
}
