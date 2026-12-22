package vn.chuyennghe.config;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;
import vn.chuyennghe.service.JobService;

import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class JobExpirySchedulerTest {
    @Test
    void dailyScheduleUsesConfiguredBusinessTimezone() throws Exception {
        Scheduled scheduled = JobExpiryScheduler.class.getMethod("daily").getAnnotation(Scheduled.class);
        assertEquals("${app.time-zone:Asia/Ho_Chi_Minh}", scheduled.zone());
    }

    @Test
    void jobSchedulerDoesNotDependOnOfferExpiry() {
        JobService service = mock(JobService.class);
        when(service.expireOverdueJobs()).thenReturn(1);
        JobExpiryScheduler scheduler = new JobExpiryScheduler(service);

        scheduler.onStartup();
        scheduler.daily();

        verify(service, times(2)).expireOverdueJobs();
    }
}
