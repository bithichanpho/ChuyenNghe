package vn.chuyennghe.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IApplicationStatusHistoryRepository;

import java.time.LocalDateTime;
import java.time.Clock;

/** Backfill tối thiểu cho application cũ sau khi bổ sung status history. */
@Component
@Order(110)
@RequiredArgsConstructor
@Slf4j
public class ApplicationStatusHistoryBackfillRunner implements CommandLineRunner {
    private final IApplicationRepository applicationRepository;
    private final IApplicationStatusHistoryRepository historyRepository;
    private final Clock clock;

    static final String LEGACY_BACKFILL_NOTE = "LEGACY_BACKFILL — Trạng thái hiện tại tại thời điểm migration; không có lịch sử transition trước đó.";

    @Override
    @Transactional
    public void run(String... args) {
        int created = 0;
        for (Application app : applicationRepository.findAll()) {
            if (app == null || app.getId() == null || app.getStatus() == null || historyRepository.existsByApplicationId(app.getId())) continue;
            LocalDateTime eventTime = LocalDateTime.now(clock);
            historyRepository.save(new ApplicationStatusHistory(app, null, app.getStatus(), null, eventTime, LEGACY_BACKFILL_NOTE));
            created++;
        }
        if (created > 0) log.info("Đã backfill {} bản ghi application status history.", created);
    }
}
