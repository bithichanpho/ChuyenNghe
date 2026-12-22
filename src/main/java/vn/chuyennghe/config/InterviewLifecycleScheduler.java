package vn.chuyennghe.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.chuyennghe.model.entity.InterviewStatus;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.service.InterviewService;

import java.time.LocalDateTime;
import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Vòng đời tự động của interview:
 * - nhắc lịch một lần trong 24 giờ trước giờ bắt đầu;
 * - không tự suy diễn việc ứng viên vắng mặt khi lịch đã qua.
 *
 * Mỗi interview được xử lý trong transaction riêng và khóa pessimistic ở service,
 * vì vậy nhiều instance ứng dụng chạy scheduler song song vẫn không gửi trùng nhắc lịch.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class InterviewLifecycleScheduler {

    private static final Collection<InterviewStatus> ACTIVE_STATUSES =
            List.of(InterviewStatus.SCHEDULED, InterviewStatus.CONFIRMED);

    private final IInterviewRepository interviewRepository;
    private final InterviewService interviewService;
    private final Clock clock;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        runNow();
    }

    @Scheduled(cron = "0 */5 * * * *")
    public void everyFiveMinutes() {
        runNow();
    }

    private void runNow() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime reminderUntil = now.plusHours(InterviewService.REMINDER_HOURS_BEFORE);
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        ids.addAll(interviewRepository.findIdsByStatusInAndScheduledAtBetween(
                ACTIVE_STATUSES, now, reminderUntil));

        int changed = 0;
        for (Long id : ids) {
            try {
                if (interviewService.processLifecycle(id, now)) {
                    changed++;
                }
            } catch (RuntimeException ex) {
                log.warn("Không thể xử lý tự động interview #{}: {}", id, ex.getMessage());
            }
        }
        if (changed > 0) {
            log.info("Interview lifecycle scheduler đã xử lý {} lịch.", changed);
        }
    }
}
