package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.chuyennghe.model.entity.Notification;
import vn.chuyennghe.model.entity.NotificationType;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.INotificationRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock INotificationRepository repository;
    @Mock NotificationEmailService notificationEmailService;
    @org.mockito.Spy java.time.Clock clock = java.time.Clock.systemDefaultZone();
    @InjectMocks NotificationService service;

    @Test
    void candidateApplicationNotificationSchedulesEmail() {
        User candidate = new User("candidate@example.com", "hashed", "Ứng viên", Role.CANDIDATE);
        candidate.setId(10L);
        candidate.setEmailVerified(true);

        when(repository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(99L);
            return n;
        });

        Notification saved = service.notify(candidate, NotificationType.APPLICATION_STATUS,
                "Cập nhật đơn", "Đơn đã chuyển sang Xem hồ sơ.", "/candidate/applications");

        assertEquals(99L, saved.getId());
        verify(notificationEmailService).sendAfterCommit(99L);
    }

    @Test
    void screeningStatusDoesNotNotifyCandidate() {
        User candidate = new User("candidate@example.com", "hashed", "Ứng viên", Role.CANDIDATE);
        candidate.setId(11L);
        candidate.setEmailVerified(true);

        vn.chuyennghe.model.entity.Job job = new vn.chuyennghe.model.entity.Job();
        job.setTitle("Java Developer");
        vn.chuyennghe.model.entity.Application app = new vn.chuyennghe.model.entity.Application();
        app.setCandidate(candidate);
        app.setJob(job);

        service.applicationStatus(app, vn.chuyennghe.model.entity.ApplicationStatus.SCREENING,
                "Nhà tuyển dụng đang xem hồ sơ.");

        verifyNoInteractions(repository, notificationEmailService);
    }

    @Test
    void employerNotificationDoesNotScheduleCandidateEmail() {
        User employer = new User("employer@example.com", "hashed", "Nhà tuyển dụng", Role.EMPLOYER);
        employer.setId(20L);
        employer.setEmailVerified(true);

        when(repository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(100L);
            return n;
        });

        service.notify(employer, NotificationType.APPLICATION_STATUS,
                "Ứng viên mới", "Có ứng viên mới.", "/employer/candidates");

        verifyNoInteractions(notificationEmailService);
    }

    @Test
    void markAllReadUsesOwnedBulkUpdate() {
        User user = new User("one@example.com", "hash", "One", Role.CANDIDATE); user.setId(1L);
        service.markAllRead(user);
        verify(repository).markAllRead(eq(1L), any(java.time.LocalDateTime.class));
        verify(repository, never()).findByRecipientOrderByCreatedAtDesc(any());
    }
}
