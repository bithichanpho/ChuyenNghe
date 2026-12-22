package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.*;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminReadServiceTest {
    @Mock IUserRepository users;
    @Mock ICompanyRepository companies;
    @Mock ICandidateProfileRepository profiles;
    @Mock IApplicationRepository applications;
    @Mock IApplicationStatusHistoryRepository statusHistories;
    @Mock IInterviewRepository interviews;
    @Mock ICandidateEvaluationRepository evaluations;
    @Mock IJobRepository jobs;
    @Mock IAuditLogRepository audits;
    @Mock UserService userService;

    private AdminReadService service() {
        return new AdminReadService(users, companies, profiles, applications, statusHistories,
                interviews, evaluations, jobs, audits, userService);
    }

    @Test
    void candidateHistoryIsScopedToRequestedCandidate() {
        User candidate = user(11L, Role.CANDIDATE);
        Application application = new Application();
        application.setId(101L);
        application.setCandidate(candidate);
        application.setAppliedAt(LocalDateTime.of(2026, 10, 1, 8, 0));
        ApplicationStatusHistory transition = new ApplicationStatusHistory(application,
                ApplicationStatus.SUBMITTED, ApplicationStatus.SCREENING, null,
                LocalDateTime.of(2026, 10, 2, 9, 0), "Đã xem hồ sơ");
        Interview interview = new Interview();
        interview.setApplication(application);
        interview.setCreatedAt(LocalDateTime.of(2026, 10, 3, 10, 0));
        interview.setScheduledAt(LocalDateTime.of(2026, 10, 4, 10, 0));
        interview.setUpdatedAt(LocalDateTime.of(2026, 10, 4, 12, 0));
        Offer offer = new Offer();
        offer.setApplication(application);
        offer.setSalary(30);
        offer.setCreatedAt(LocalDateTime.of(2026, 10, 5, 11, 0));
        offer.setUpdatedAt(offer.getCreatedAt());
        application.setOffer(offer);
        PageRequest page = PageRequest.of(0, 20);
        when(users.findForAdminDetail(11L)).thenReturn(Optional.of(candidate));
        when(profiles.findByUserId(11L)).thenReturn(Optional.empty());
        when(applications.findByCandidateOrderByAppliedAtDesc(candidate, page))
                .thenReturn(new PageImpl<>(List.of(application), page, 1));
        when(statusHistories.findForApplicationsNewestFirst(List.of(101L))).thenReturn(List.of(transition));
        when(interviews.findForApplicationsLatestFirst(List.of(101L))).thenReturn(List.of(interview));
        when(audits.findAccountActivity(11L, page)).thenReturn(Page.empty(page));

        AdminReadService.AccountDetail detail = service().account(11L, page, page, page, page, page);

        assertEquals(1, detail.applications().getTotalElements());
        assertEquals(List.of("Đã nhận đề nghị làm việc", "Cập nhật phỏng vấn", "Đã lên lịch phỏng vấn",
                        "Chuyển trạng thái hồ sơ", "Đã nộp đơn ứng tuyển"),
                detail.applicationHistories().getFirst().items().stream().map(AdminReadService.AdminActivityItem::title).toList());
        verify(applications).findByCandidateOrderByAppliedAtDesc(candidate, page);
        verify(jobs, never()).findByCreatedByIdOrderByPostedAtDesc(any(), any());
        verify(interviews, never()).findByInterviewerUserIdOrderByScheduledAtDesc(any(), any());
    }

    @Test
    void employerActivityUsesRequestedCreatorInterviewerAndEvaluatorId() {
        User employer = user(22L, Role.EMPLOYER);
        PageRequest page = PageRequest.of(0, 20);
        when(users.findForAdminDetail(22L)).thenReturn(Optional.of(employer));
        when(jobs.findByCreatedByIdOrderByPostedAtDesc(22L, page)).thenReturn(Page.empty(page));
        when(interviews.findByInterviewerUserIdOrderByScheduledAtDesc(22L, page)).thenReturn(Page.empty(page));
        when(evaluations.findByEvaluatorIdOrderByUpdatedAtDesc(22L, page)).thenReturn(Page.empty(page));
        when(audits.findAccountActivity(22L, page)).thenReturn(Page.empty(page));

        service().account(22L, page, page, page, page, page);

        verify(jobs).findByCreatedByIdOrderByPostedAtDesc(22L, page);
        verify(interviews).findByInterviewerUserIdOrderByScheduledAtDesc(22L, page);
        verify(evaluations).findByEvaluatorIdOrderByUpdatedAtDesc(22L, page);
        verify(applications, never()).findByCandidateOrderByAppliedAtDesc(any(), any());
    }

    @Test
    void auditDrillDownLinksOnlyToEntitiesThatStillExist() {
        AuditLog existing = audit("JOB", 8L);
        AuditLog deleted = audit("JOB", 9L);
        Job job = new Job();
        job.setId(8L);
        when(jobs.findAllById(java.util.Set.of(8L, 9L))).thenReturn(List.of(job));

        List<AdminReadService.AuditRow> rows = service().decorateAudit(new PageImpl<>(List.of(existing, deleted)));

        assertEquals("/admin/jobs/8", rows.get(0).entityHref());
        assertNull(rows.get(1).entityHref());
    }

    @Test
    void candidateTimelineUsesPersistedConfirmedResponseInsteadOfCurrentInterviewStatus() {
        AdminReadService.AdminActivityItem response = candidateResponseItem(
                CandidateInterviewResponse.CONFIRMED, InterviewStatus.COMPLETED, "Ứng viên đã xác nhận lịch.");

        assertEquals("Đã xác nhận lịch phỏng vấn", response.description());
        assertFalse(response.description().contains(InterviewStatus.COMPLETED.getLabel()));
    }

    @Test
    void candidateTimelineUsesPersistedDeclinedResponseAndReason() {
        AdminReadService.AdminActivityItem response = candidateResponseItem(
                CandidateInterviewResponse.DECLINED, InterviewStatus.CANCELLED, "Trùng lịch học");

        assertEquals("Đã từ chối lịch phỏng vấn · Lý do: Trùng lịch học", response.description());
    }

    @Test
    void legacyCandidateResponseIsNeutralWhenExactMeaningWasNotPersisted() {
        AdminReadService.AdminActivityItem response = candidateResponseItem(
                null, InterviewStatus.COMPLETED, null);

        assertTrue(response.description().contains("Dữ liệu cũ không lưu chi tiết phản hồi"));
        assertFalse(response.description().contains(InterviewStatus.COMPLETED.getLabel()));
    }

    private AdminReadService.AdminActivityItem candidateResponseItem(CandidateInterviewResponse responseType,
                                                                      InterviewStatus currentStatus,
                                                                      String responseNote) {
        User candidate = user(31L, Role.CANDIDATE);
        Application application = new Application();
        application.setId(301L);
        application.setCandidate(candidate);
        application.setAppliedAt(LocalDateTime.of(2026, 9, 1, 8, 0));
        Interview interview = new Interview();
        interview.setId(401L);
        interview.setApplication(application);
        interview.setRoundNumber(1);
        interview.setScheduledAt(LocalDateTime.of(2026, 9, 3, 10, 0));
        interview.setCreatedAt(LocalDateTime.of(2026, 9, 2, 8, 0));
        interview.setUpdatedAt(interview.getCreatedAt());
        interview.setCandidateRespondedAt(LocalDateTime.of(2026, 9, 2, 9, 0));
        interview.setCandidateResponseType(responseType);
        interview.setCandidateResponseNote(responseNote);
        interview.setStatus(currentStatus);
        PageRequest page = PageRequest.of(0, 20);
        when(users.findForAdminDetail(31L)).thenReturn(Optional.of(candidate));
        when(profiles.findByUserId(31L)).thenReturn(Optional.empty());
        when(applications.findByCandidateOrderByAppliedAtDesc(candidate, page))
                .thenReturn(new PageImpl<>(List.of(application), page, 1));
        when(statusHistories.findForApplicationsNewestFirst(List.of(301L))).thenReturn(List.of());
        when(interviews.findForApplicationsLatestFirst(List.of(301L))).thenReturn(List.of(interview));
        when(audits.findAccountActivity(31L, page)).thenReturn(Page.empty(page));

        return service().account(31L, page, page, page, page, page)
                .applicationHistories().getFirst().items().stream()
                .filter(item -> "Ứng viên phản hồi lịch phỏng vấn".equals(item.title()))
                .findFirst().orElseThrow();
    }

    private AuditLog audit(String type, Long id) {
        AuditLog log = new AuditLog();
        log.setEntityType(type);
        log.setEntityId(id);
        log.setAction("TEST");
        return log;
    }

    private User user(Long id, Role role) {
        User user = new User(role.name().toLowerCase() + "@test.local", "hashed", role.name(), role);
        user.setId(id);
        return user;
    }
}
