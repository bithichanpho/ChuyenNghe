package vn.chuyennghe.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.chuyennghe.service.OfferService;

/**
 * Vòng đời tự động của Offer:
 * - chạy ngay khi ứng dụng sẵn sàng;
 * - quét mỗi 10 phút để hết hạn offer kịp thời;
 * - nhắc ứng viên một lần khi offer còn tối đa 24 giờ là hết hạn.
 * Mọi thay đổi dữ liệu vẫn đi qua OfferService -> ApplicationService với lock order Job -> Offer.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OfferLifecycleScheduler {

    private final OfferService offerService;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        runNow();
    }

    @Scheduled(cron = "0 */10 * * * *")
    public void everyTenMinutes() {
        runNow();
    }

    private void runNow() {
        int expired = offerService.expireOverdueOffers();
        if (expired > 0) {
            log.info("Offer lifecycle scheduler đã chuyển {} offer quá hạn sang EXPIRED.", expired);
        }
        // Nhắc hạn chạy sau bước hết hạn và được tách lỗi riêng: nhắc thất bại không được ảnh hưởng việc hết hạn offer.
        try {
            int reminded = offerService.sendOfferReminders();
            if (reminded > 0) {
                log.info("Offer lifecycle scheduler đã nhắc hạn {} offer.", reminded);
            }
        } catch (RuntimeException ex) {
            log.warn("Không thể chạy bước nhắc hạn offer: {}", ex.getMessage());
        }
    }
}
