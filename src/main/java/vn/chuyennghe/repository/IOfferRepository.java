package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.Offer;
import vn.chuyennghe.model.entity.OfferStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.repository.query.Param;

public interface IOfferRepository extends JpaRepository<Offer, Long> {
    Optional<Offer> findByApplication(Application application);
    Optional<Offer> findByApplicationId(Long applicationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Offer o where o.application.id = :applicationId")
    Optional<Offer> findByApplicationIdForUpdate(@Param("applicationId") Long applicationId);
    List<Offer> findByStatusAndExpiresAtLessThanEqual(OfferStatus status, LocalDateTime time);

    /** Offer đang chờ phản hồi, sắp hết hạn trong khoảng (now, until] và chưa được nhắc. */
    @Query("""
            select o.id from Offer o
            where o.status = :status
              and o.reminderSentAt is null
              and o.expiresAt > :now
              and o.expiresAt <= :until
            order by o.expiresAt asc
            """)
    List<Long> findIdsNeedingReminder(@Param("status") OfferStatus status,
                                      @Param("now") LocalDateTime now,
                                      @Param("until") LocalDateTime until);

    @Query("select count(o) from Offer o where o.application.job.id = :jobId and o.status = :status")
    long countByJobIdAndStatus(@Param("jobId") Long jobId, @Param("status") OfferStatus status);
}
