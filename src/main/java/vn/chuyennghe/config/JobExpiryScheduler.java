package vn.chuyennghe.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.chuyennghe.service.JobService;

/**
 * Tự động chuyển tin tuyển dụng quá hạn sang trạng thái "Hết hạn".
 * Job expiry chạy khi khởi động và mỗi ngày lúc 00:05. Offer expiry có scheduler riêng.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class JobExpiryScheduler {

    private final JobService jobService;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        expire();
    }

    @Scheduled(cron = "0 5 0 * * *", zone = "${app.time-zone:Asia/Ho_Chi_Minh}")
    public void daily() {
        expire();
    }

    private void expire() {
        int n = jobService.expireOverdueJobs();
        if (n > 0) {
            log.info("Đã chuyển {} tin quá hạn sang trạng thái Hết hạn.", n);
        }
    }
}
