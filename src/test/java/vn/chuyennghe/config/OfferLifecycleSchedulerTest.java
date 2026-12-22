package vn.chuyennghe.config;

import org.junit.jupiter.api.Test;
import vn.chuyennghe.service.OfferService;

import static org.mockito.Mockito.*;

class OfferLifecycleSchedulerTest {

    @Test
    void schedulerExpiresOverdueOffersOnStartupAndOnScheduledRun() {
        OfferService service = mock(OfferService.class);
        when(service.expireOverdueOffers()).thenReturn(2).thenReturn(1);
        OfferLifecycleScheduler scheduler = new OfferLifecycleScheduler(service);

        scheduler.onStartup();
        scheduler.everyTenMinutes();

        verify(service, times(2)).expireOverdueOffers();
    }

    @Test
    void schedulerSendsRemindersAfterExpiringOverdueOffers() {
        OfferService service = mock(OfferService.class);
        when(service.expireOverdueOffers()).thenReturn(1);
        when(service.sendOfferReminders()).thenReturn(2);
        OfferLifecycleScheduler scheduler = new OfferLifecycleScheduler(service);

        scheduler.everyTenMinutes();

        org.mockito.InOrder order = inOrder(service);
        order.verify(service).expireOverdueOffers();
        order.verify(service).sendOfferReminders();
    }

    @Test
    void reminderFailureDoesNotBreakTheScheduler() {
        OfferService service = mock(OfferService.class);
        when(service.sendOfferReminders()).thenThrow(new IllegalStateException("smtp down"));
        OfferLifecycleScheduler scheduler = new OfferLifecycleScheduler(service);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(scheduler::onStartup);
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(scheduler::everyTenMinutes);
        verify(service, times(2)).expireOverdueOffers();
    }
}
