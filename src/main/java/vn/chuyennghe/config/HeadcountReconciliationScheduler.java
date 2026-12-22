package vn.chuyennghe.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.service.ApplicationService;

import java.util.List;

/**
 * Đối soát headcount định kỳ: tin đã đủ người nhận (ACCEPTED >= quantity) thì phải CLOSED
 * và các hồ sơ còn đang xử lý phải được đóng. Đường chính vẫn là lúc ứng viên nhận offer hoặc khi
 * đổi quantity; scheduler này chỉ là lưới an toàn cho trường hợp dữ liệu bị lệch.
 *
 * Việc sửa thật dùng đúng logic {@code reconcileHeadcount} sẵn có, dưới khóa Job và trong transaction
 * riêng cho từng job, nên không thay đổi nghiệp vụ và an toàn khi nhiều instance cùng chạy
 * (instance sau thấy dữ liệu đã khớp nên không làm gì).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class HeadcountReconciliationScheduler {

    private final IJobRepository jobRepository;
    private final ApplicationService applicationService;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        runNow();
    }

    /** Mỗi giờ, vào phút 15. */
    @Scheduled(cron = "0 15 * * * *")
    public void hourly() {
        runNow();
    }

    int runNow() {
        List<Long> jobIds;
        try {
            jobIds = jobRepository.findIdsNeedingHeadcountReconciliation();
        } catch (RuntimeException ex) {
            log.warn("Không thể quét headcount cần đối soát: {}", ex.getMessage());
            return 0;
        }
        int reconciled = 0;
        for (Long jobId : jobIds) {
            try {
                applicationService.reconcileHeadcountByJobId(jobId);
                reconciled++;
            } catch (RuntimeException ex) {
                log.warn("Không thể đối soát headcount cho job #{}: {}", jobId, ex.getMessage());
            }
        }
        if (reconciled > 0) {
            log.info("Headcount reconciliation đã đối soát {} tin tuyển dụng.", reconciled);
        }
        return reconciled;
    }
}
