package vn.chuyennghe.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ConflictException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.dto.request.JobRequest;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.ISavedJobRepository;

import java.time.LocalDate;
import java.time.Clock;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static vn.chuyennghe.service.TestData.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JobServiceTest {

    @Mock IJobRepository jobRepository;
    @Mock IApplicationRepository applicationRepository;
    @Mock ISavedJobRepository savedJobRepository;
    @Mock AuditLogService auditLogService;
    @Mock NotificationService notificationService;
    @Mock UserService userService;
    @Mock ApplicationService applicationService;
    @Spy Clock clock = Clock.systemDefaultZone();
    @InjectMocks JobService service;

    Company company;
    User employer;

    @BeforeEach
    void setUp() {
        company = company(1);
        employer = employer(20, company, UserStatus.ACTIVE);
        doNothing().when(userService).assertCanManageCompany(employer);
        when(jobRepository.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
    }

    private Job stored(JobStatus status) {
        Job j = job(100, company, status);
        j.setCreatedBy(employer);
        when(jobRepository.findById(100L)).thenReturn(Optional.of(j));
        when(jobRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(j));
        doNothing().when(applicationService).reconcileHeadcount(j);
        return j;
    }

    @Test
    void savedJobPublicAvailabilityRejectsExpiredAndClosedJobs() {
        Job active = stored(JobStatus.ACTIVE);
        active.setDeadline(LocalDate.now().plusDays(1));
        assertTrue(service.isPubliclyAvailable(active));
        active.setDeadline(LocalDate.now().minusDays(1));
        assertFalse(service.isPubliclyAvailable(active));
        assertEquals("Đã hết hạn", service.publicAvailabilityLabel(active));
        active.setDeadline(LocalDate.now().plusDays(1));
        active.setStatus(JobStatus.CLOSED);
        assertFalse(service.isPubliclyAvailable(active));
        assertEquals("Không còn tuyển", service.publicAvailabilityLabel(active));
    }

    /* ---------------- quyền đăng tin ---------------- */

    @Test
    void employerWithoutCompanyCannotPost() {
        User loner = employer(21, null, UserStatus.ACTIVE);
        doThrow(new BadRequestException("Chỉ tài khoản nhà tuyển dụng mới được thao tác.")).when(userService).assertCanManageCompany(loner);
        assertThrows(BadRequestException.class, () -> service.assertCanPost(loner));
    }

    @Test
    void unverifiedCompanyCannotPostEvenWhenEmployerIsActive() {
        Company hidden = company(99);
        hidden.setVerified(false);
        User active = employer(99, hidden, UserStatus.ACTIVE);
        doThrow(new BadRequestException("Công ty chưa được xác minh.")).when(userService).assertCanManageCompany(active);
        assertThrows(BadRequestException.class, () -> service.assertCanPost(active));
    }

    @Test
    void unverifiedOrLockedEmployerCannotPost() {
        User pending = employer(22, company, UserStatus.PENDING_VERIFICATION);
        User locked = employer(23, company, UserStatus.LOCKED);
        doThrow(new BadRequestException("Tài khoản chưa được admin xác minh.")).when(userService).assertCanManageCompany(pending);
        doThrow(new BadRequestException("Tài khoản bị khoá.")).when(userService).assertCanManageCompany(locked);
        assertThrows(BadRequestException.class, () -> service.assertCanPost(pending));
        assertThrows(BadRequestException.class, () -> service.assertCanPost(locked));
        assertDoesNotThrow(() -> service.assertCanPost(employer));
    }

    @Test
    void employerCannotReadAnotherCompanyJob() {
        stored(JobStatus.ACTIVE);
        assertThrows(BadRequestException.class, () -> service.findJobOfCompany(100L, 2L));
    }

    /* ---------------- tạo tin + validate ---------------- */

    @Test
    void newJobAlwaysWaitsForApproval() {
        JobRequest form = formLike(job(0, company, JobStatus.ACTIVE));
        form.setId(null);
        Job created = service.createFromForm(form, employer);
        assertEquals(JobStatus.PENDING_APPROVAL, created.getStatus());
        assertSame(company, created.getCompany());
        assertSame(employer, created.getCreatedBy());
    }

    @Test
    void salaryMinMustNotExceedMax() {
        JobRequest form = formLike(job(0, company, JobStatus.ACTIVE));
        form.setSalaryMin(30);
        form.setSalaryMax(20);
        assertThrows(BadRequestException.class, () -> service.createFromForm(form, employer));
    }

    @Test
    void negotiableIgnoresSalaryRange() {
        JobRequest form = formLike(job(0, company, JobStatus.ACTIVE));
        form.setSalaryMin(30);
        form.setSalaryMax(20);
        form.setNegotiable(true);
        Job created = service.createFromForm(form, employer);
        assertNull(created.getSalaryMin());
        assertNull(created.getSalaryMax());
    }

    @Test
    void deadlineCannotBeInThePast() {
        JobRequest form = formLike(job(0, company, JobStatus.ACTIVE));
        form.setDeadline(LocalDate.now().minusDays(1));
        assertThrows(BadRequestException.class, () -> service.createFromForm(form, employer));

        form.setDeadline(LocalDate.now());
        assertDoesNotThrow(() -> service.createFromForm(form, employer));
    }

    /* ---------------- sửa tin ---------------- */

    @Test
    void minorEditKeepsActiveJobVisible() {
        Job j = stored(JobStatus.ACTIVE);
        JobRequest form = formLike(j);
        form.setTags("Hybrid, React");
        form.setDeadline(LocalDate.now().plusDays(30));
        service.updateFromForm(j, form, employer, j.getVersion());
        assertEquals(JobStatus.ACTIVE, j.getStatus());
        assertEquals("Hybrid, React", j.getTags());
    }

    @Test
    void materialEditSendsActiveJobBackToReview() {
        Job j = stored(JobStatus.ACTIVE);
        JobRequest form = formLike(j);
        form.setDescription("Mô tả đã thay đổi");
        service.updateFromForm(j, form, employer, j.getVersion());
        assertEquals(JobStatus.PENDING_APPROVAL, j.getStatus());
    }

    @Test
    void salaryChangeIsMaterial() {
        Job j = stored(JobStatus.ACTIVE);
        JobRequest form = formLike(j);
        form.setSalaryMax(50);
        service.updateFromForm(j, form, employer, j.getVersion());
        assertEquals(JobStatus.PENDING_APPROVAL, j.getStatus());
    }

    @Test
    void editingRejectedJobResubmitsAndClearsReason() {
        Job j = stored(JobStatus.REJECTED);
        j.setRejectionReason("Thiếu thông tin");
        service.updateFromForm(j, formLike(j), employer, j.getVersion());
        assertEquals(JobStatus.PENDING_APPROVAL, j.getStatus());
        assertNull(j.getRejectionReason());
    }

    @Test
    void editingClosedJobReopensViaReview() {
        Job j = stored(JobStatus.CLOSED);
        service.updateFromForm(j, formLike(j), employer, j.getVersion());
        assertEquals(JobStatus.PENDING_APPROVAL, j.getStatus());
    }

    @Test
    void editingWithPastDeadlineIsRejected() {
        Job j = stored(JobStatus.EXPIRED);
        JobRequest form = formLike(j);
        form.setDeadline(LocalDate.now().minusDays(3));
        assertThrows(BadRequestException.class, () -> service.updateFromForm(j, form, employer, j.getVersion()));
    }

    @Test
    void staleJobVersionIsRejectedBeforeWriting() {
        Job j = stored(JobStatus.ACTIVE);
        JobRequest form = formLike(j);
        form.setVersion(j.getVersion() + 1);
        assertThrows(vn.chuyennghe.common.exception.ConflictException.class,
                () -> service.updateFromForm(j, form, employer, form.getVersion()));
        assertEquals(JobStatus.ACTIVE, j.getStatus());
    }

    @Test
    void missingJobVersionIsRejectedBeforeWriting() {
        Job j = stored(JobStatus.ACTIVE);
        JobRequest form = formLike(j);
        assertThrows(ConflictException.class, () -> service.updateFromForm(j, form, employer, null));
        assertEquals(JobStatus.ACTIVE, j.getStatus());
    }

    /* ---------------- duyệt tin ---------------- */

    @Test
    void adminApprovesPendingJob() {
        Job j = stored(JobStatus.PENDING_APPROVAL);
        service.approve(100L, employer, j.getVersion());
        assertEquals(JobStatus.ACTIVE, j.getStatus());
    }

    @Test
    void approveOrRejectOnlyWorksOnPendingJobs() {
        for (JobStatus s : new JobStatus[]{JobStatus.CLOSED, JobStatus.REJECTED, JobStatus.EXPIRED, JobStatus.ACTIVE}) {
            Job j = stored(s);
            assertThrows(BadRequestException.class, () -> service.approve(100L, employer, j.getVersion()), "approve từ " + s);
            assertThrows(BadRequestException.class, () -> service.reject(100L, "x", employer, j.getVersion()), "reject từ " + s);
            assertEquals(s, j.getStatus(), "trạng thái không được đổi");
        }
    }

    @Test
    void rejectRequiresReasonAndStoresTrimmedReason() {
        Job j = stored(JobStatus.PENDING_APPROVAL);
        service.reject(100L, "  Thiếu mô tả lương  ", employer, j.getVersion());
        assertEquals(JobStatus.REJECTED, j.getStatus());
        assertEquals("Thiếu mô tả lương", j.getRejectionReason());

        Job k = stored(JobStatus.PENDING_APPROVAL);
        for (String reason : new String[]{null, "", "   "}) {
            FieldValidationException error = assertThrows(FieldValidationException.class,
                    () -> service.reject(100L, reason, employer, k.getVersion()));
            assertEquals("reason", error.getField());
            assertEquals(JobStatus.PENDING_APPROVAL, k.getStatus());
        }
        FieldValidationException tooLong = assertThrows(FieldValidationException.class,
                () -> service.reject(100L, "x".repeat(1001), employer, k.getVersion()));
        assertEquals("reason", tooLong.getField());
    }

    @Test
    void rejectIncludesAdminReasonInAuditAndEmployerNotification() {
        Job j = stored(JobStatus.PENDING_APPROVAL);
        when(userService.recruitmentNotificationRecipient(company, employer)).thenReturn(employer);
        service.reject(100L, "  Thiếu thông tin quyền lợi  ", employer, 0L);
        assertEquals(JobStatus.REJECTED, j.getStatus());
        verify(auditLogService).record(eq(employer), eq("REJECT_JOB"), eq("JOB"), eq(100L),
                eq(JobStatus.PENDING_APPROVAL.name()), eq(JobStatus.REJECTED.name()), contains("Thiếu thông tin quyền lợi"));
        verify(notificationService).notify(eq(employer), eq(NotificationType.JOB_MODERATION), anyString(),
                contains("Thiếu thông tin quyền lợi"), anyString());
    }

    @Test
    void staleModerationVersionIsRejected() {
        Job j = stored(JobStatus.PENDING_APPROVAL);
        assertThrows(vn.chuyennghe.common.exception.ConflictException.class,
                () -> service.approve(100L, employer, j.getVersion() + 1));
        assertThrows(vn.chuyennghe.common.exception.ConflictException.class,
                () -> service.reject(100L, "Thiếu mô tả", employer, j.getVersion() + 1));
        assertEquals(JobStatus.PENDING_APPROVAL, j.getStatus());
    }

    @Test
    void missingModerationVersionIsRejected() {
        Job j = stored(JobStatus.PENDING_APPROVAL);
        assertThrows(ConflictException.class, () -> service.approve(100L, employer, null));
        assertThrows(ConflictException.class, () -> service.reject(100L, "Thiếu mô tả", employer, null));
        assertEquals(JobStatus.PENDING_APPROVAL, j.getStatus());
    }

    /* ---------------- đóng / xoá tin ---------------- */

    @Test
    void employerCanCloseOpenJob() {
        Job j = stored(JobStatus.ACTIVE);
        service.close(100L, 1L, employer);
        assertEquals(JobStatus.CLOSED, j.getStatus());
    }

    @Test
    void explicitCloseStopsOpenApplicationPipeline() {
        Job j = stored(JobStatus.ACTIVE);
        service.close(100L, 1L, employer);
        verify(applicationService).closeOpenPipelineForJob(eq(j), contains("được đóng"), eq(employer));
    }

    @Test
    void rejectingAnEditedJobKeepsExistingApplicationPipeline() {
        Job j = stored(JobStatus.PENDING_APPROVAL);
        when(applicationRepository.countByJobId(100L)).thenReturn(4L);
        when(userService.recruitmentNotificationRecipient(any(), any())).thenReturn(employer);
        service.reject(100L, "Thiếu mô tả", employer, j.getVersion());
        assertEquals(JobStatus.REJECTED, j.getStatus());
        verify(applicationService, never()).closeOpenPipelineForJob(any(), anyString(), any());
        verify(notificationService).notify(any(), eq(NotificationType.JOB_MODERATION), anyString(),
                contains("vẫn được tiếp tục xử lý"), anyString());
    }

    @Test
    void employerCanStillCloseRejectedJobToStopItsPipeline() {
        Job j = stored(JobStatus.REJECTED);
        service.close(100L, 1L, employer);
        assertEquals(JobStatus.CLOSED, j.getStatus());
        verify(applicationService).closeOpenPipelineForJob(eq(j), contains("được đóng"), eq(employer));
    }

    @Test
    void cannotCloseAlreadyFinishedJobOrOtherCompanyJob() {
        stored(JobStatus.CLOSED);
        assertThrows(BadRequestException.class, () -> service.close(100L, 1L, employer));
        stored(JobStatus.ACTIVE);
        assertThrows(BadRequestException.class, () -> service.close(100L, 2L, employer));
    }

    @Test
    void deleteJobWithApplicationsOnlyClosesIt() {
        Job j = stored(JobStatus.ACTIVE);
        when(applicationRepository.countByJobId(100L)).thenReturn(3L);
        assertFalse(service.deleteJob(100L, 1L, employer));
        assertEquals(JobStatus.CLOSED, j.getStatus());
        verify(jobRepository, never()).delete(any());
    }

    @Test
    void deleteJobWithoutApplicationsRemovesIt() {
        Job j = stored(JobStatus.PENDING_APPROVAL);
        when(applicationRepository.countByJobId(100L)).thenReturn(0L);
        assertTrue(service.deleteJob(100L, 1L, employer));
        verify(savedJobRepository).deleteByJobId(100L);
        verify(jobRepository).delete(j);
    }

    @Test
    void employerCannotDeleteAnotherCompanysJob() {
        stored(JobStatus.ACTIVE);
        assertThrows(BadRequestException.class, () -> service.deleteJob(100L, 2L, employer));
    }

    /* ---------------- tra cứu công khai ---------------- */

    @Test
    void openJobThatDoesNotExistIsNotFound() {
        when(jobRepository.findVisibleByIdAndStatus(eq(404L), eq(JobStatus.ACTIVE), any(LocalDate.class))).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.openJob(404L));
    }
    @Test
    void forceCloseStopsOpenApplicationPipeline() {
        Job j = stored(JobStatus.ACTIVE);
        service.forceClose(100L, "Vi phạm", employer, 0L);
        verify(applicationService).closeOpenPipelineForJob(eq(j), contains("bị quản trị viên gỡ"), eq(employer));
    }

    @Test
    void forceCloseRejectsMissingOrBlankReasonAndKeepsJobActive() {
        Job j = stored(JobStatus.ACTIVE);

        for (String reason : new String[]{null, "", "     "}) {
            FieldValidationException error = assertThrows(FieldValidationException.class,
                    () -> service.forceClose(100L, reason, employer, 0L));
            assertEquals("reason", error.getField());
            assertEquals(JobStatus.ACTIVE, j.getStatus());
        }

        verify(applicationService, never()).closeOpenPipelineForJob(any(), anyString(), any());
    }

    @Test
    void forceCloseRejectsReasonOverMaximumLengthAndKeepsJobActive() {
        Job j = stored(JobStatus.ACTIVE);

        FieldValidationException error = assertThrows(FieldValidationException.class,
                () -> service.forceClose(100L, "x".repeat(1001), employer, 0L));

        assertEquals("reason", error.getField());
        assertEquals(JobStatus.ACTIVE, j.getStatus());
    }

    @Test
    void forceCloseWithValidReasonClosesAndIncludesReasonInAuditAndNotification() {
        Job j = stored(JobStatus.ACTIVE);
        when(userService.recruitmentNotificationRecipient(company, employer)).thenReturn(employer);

        service.forceClose(100L, "  Vi phạm nội dung  ", employer, 0L);

        assertEquals(JobStatus.CLOSED, j.getStatus());
        assertEquals("Vi phạm nội dung", j.getRejectionReason());
        verify(auditLogService).record(eq(employer), eq("FORCE_CLOSE_JOB"), eq("JOB"), eq(100L),
                eq(JobStatus.ACTIVE.name()), eq(JobStatus.CLOSED.name()), contains("Vi phạm nội dung"));
        verify(notificationService).notify(eq(employer), eq(NotificationType.JOB_MODERATION), anyString(),
                contains("Vi phạm nội dung"), anyString());
    }

    @Test
    void forceCloseOfClosedJobIsGlobalBusinessErrorNotReasonFieldError() {
        Job j = stored(JobStatus.CLOSED);

        BadRequestException error = assertThrows(BadRequestException.class,
                () -> service.forceClose(100L, "Vi phạm nội dung", employer, 0L));

        assertFalse(error instanceof FieldValidationException);
        assertEquals(JobStatus.CLOSED, j.getStatus());
    }

    @Test
    void forceCloseRejectsStaleOrMissingVersionWithoutClosingJob() {
        Job j = stored(JobStatus.ACTIVE);

        assertThrows(ConflictException.class,
                () -> service.forceClose(100L, "Vi phạm nội dung", employer, 1L));
        assertThrows(ConflictException.class,
                () -> service.forceClose(100L, "Vi phạm nội dung", employer, null));

        assertEquals(JobStatus.ACTIVE, j.getStatus());
        verify(applicationService, never()).closeOpenPipelineForJob(any(), anyString(), any());
    }

    @Test
    void expirationOnlyNotifiesExistingPipeline() {
        Job j = stored(JobStatus.ACTIVE);
        j.setDeadline(LocalDate.now().minusDays(1));
        when(jobRepository.findByStatusInAndDeadlineBefore(anyList(), any())).thenReturn(java.util.List.of(j));
        int count = service.expireOverdueJobs();
        assertEquals(1, count);
        assertEquals(JobStatus.EXPIRED, j.getStatus());
        verify(applicationService).notifyExpiredPipeline(j);
        verify(applicationService, never()).closeOpenPipelineForJob(any(), anyString(), any());
    }

    @Test
    void expirationSkipsJobWhoseDeadlineWasExtendedBeforeLockWasAcquired() {
        Job j = stored(JobStatus.ACTIVE);
        j.setDeadline(LocalDate.now().plusDays(5));
        when(jobRepository.findByStatusInAndDeadlineBefore(anyList(), any())).thenReturn(java.util.List.of(j));

        assertEquals(0, service.expireOverdueJobs());
        assertEquals(JobStatus.ACTIVE, j.getStatus());
        verify(applicationService, never()).notifyExpiredPipeline(any());
    }

    @Test
    void employerCanCloseExpiredJobToStopLivePipeline() {
        Job j = stored(JobStatus.EXPIRED);
        service.close(100L, 1L, employer);
        assertEquals(JobStatus.CLOSED, j.getStatus());
        verify(applicationService).closeOpenPipelineForJob(eq(j), contains("được đóng"), eq(employer));
    }

    @Test
    void approveReassignsJobWhoseCreatorLeftTheCompany() {
        Job j = stored(JobStatus.PENDING_APPROVAL);
        User gone = employer(21, null, UserStatus.ACTIVE);
        gone.setCompany(null);
        j.setCreatedBy(gone);
        when(userService.recruitmentNotificationRecipient(company, gone)).thenReturn(employer);

        service.approve(100L, employer, j.getVersion());

        assertEquals(JobStatus.ACTIVE, j.getStatus());
        assertSame(employer, j.getCreatedBy());
    }

    @Test
    void approveFailsWhenNobodyCanTakeOverTheJob() {
        Job j = stored(JobStatus.PENDING_APPROVAL);
        User gone = employer(21, null, UserStatus.ACTIVE);
        gone.setCompany(null);
        j.setCreatedBy(gone);
        when(userService.recruitmentNotificationRecipient(company, gone)).thenReturn(null);

        assertThrows(BadRequestException.class, () -> service.approve(100L, employer, j.getVersion()));
        assertEquals(JobStatus.PENDING_APPROVAL, j.getStatus());
    }

    @Test
    void forceCloseLocksJobBeforeTouchingPipeline() {
        stored(JobStatus.ACTIVE);
        service.forceClose(100L, "Vi phạm", null, 0L);
        org.mockito.InOrder order = inOrder(jobRepository, applicationService);
        order.verify(jobRepository).findByIdForUpdate(100L);
        order.verify(applicationService).closeOpenPipelineForJob(any(), anyString(), any());
    }

}
