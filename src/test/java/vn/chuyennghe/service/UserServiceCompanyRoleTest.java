package vn.chuyennghe.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.ICandidateProfileRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.security.AuthRateLimitService;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static vn.chuyennghe.service.TestData.company;

@ExtendWith(MockitoExtension.class)
class UserServiceCompanyRoleTest {

    @Mock IUserRepository userRepository;
    @Mock ICandidateProfileRepository candidateProfileRepository;
    @Mock vn.chuyennghe.repository.ICompanyRepository companyRepository;
    @Mock vn.chuyennghe.repository.IJobRepository jobRepository;
    @Mock vn.chuyennghe.repository.IInterviewRepository interviewRepository;
    @Mock org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    @Mock CompanyService companyService;
    @Mock AuditLogService auditLogService;
    @Mock NotificationService notificationService;
    @Mock EmailVerificationService emailVerificationService;
    @Mock AuthRateLimitService authRateLimitService;
    @Mock FileStorageService fileStorageService;
    @Mock org.springframework.context.ApplicationEventPublisher eventPublisher;
    @org.mockito.Spy java.time.Clock clock = java.time.Clock.systemDefaultZone();
    @InjectMocks UserService service;

    Company company;
    User owner;
    User recruiter;
    User interviewer;

    @BeforeEach
    void setUp() {
        company = company(1);
        owner = new User("owner@example.com", "x", "Owner", Role.EMPLOYER);
        owner.setId(10L); owner.setStatus(UserStatus.ACTIVE); owner.setEmailVerified(true);
        owner.setCompany(company); owner.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
        owner.setCompanyMemberRole(CompanyMemberRole.OWNER); company.setOwner(owner);

        recruiter = new User("recruiter@example.com", "x", "Recruiter", Role.EMPLOYER);
        recruiter.setId(20L); recruiter.setStatus(UserStatus.ACTIVE); recruiter.setEmailVerified(true);
        recruiter.setCompany(company); recruiter.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        recruiter.setCompanyMemberRole(CompanyMemberRole.RECRUITER);

        interviewer = new User("interviewer@example.com", "x", "Interviewer", Role.EMPLOYER);
        interviewer.setId(30L); interviewer.setStatus(UserStatus.ACTIVE); interviewer.setEmailVerified(true);
        interviewer.setCompany(company); interviewer.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        interviewer.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
    }

    @Test
    void recruiterCanManageRecruitmentButCannotManageMembers() {
        assertDoesNotThrow(() -> service.assertCanManageCompany(recruiter));
        assertThrows(IllegalArgumentException.class, () -> service.assertCanManageMembers(recruiter));
    }

    @Test
    void interviewerCanViewAndEvaluateButCannotManageRecruitment() {
        assertDoesNotThrow(() -> service.assertCanViewCandidates(interviewer));
        assertDoesNotThrow(() -> service.assertCanEvaluateCandidates(interviewer));
        assertThrows(IllegalArgumentException.class, () -> service.assertCanManageCompany(interviewer));
    }

    @Test
    void ownerCanChangeActiveMemberRole() {
        when(companyRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(company));
        when(userRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(recruiter));
        when(jobRepository.findByCreatedById(20L)).thenReturn(java.util.List.of());

        service.changeCompanyMemberRole(owner, 20L, CompanyMemberRole.INTERVIEWER);

        assertEquals(CompanyMemberRole.INTERVIEWER, recruiter.getCompanyMemberRole());
        verify(auditLogService).recordForCompany(eq(owner), eq(1L), eq("CHANGE_COMPANY_MEMBER_ROLE"), eq("USER"), eq(20L),
                eq(CompanyMemberRole.RECRUITER.name()), eq(CompanyMemberRole.INTERVIEWER.name()), anyString());
    }

    @Test
    void demotingRecruiterWithOwnedJobsReassignsJobsBeforeRoleChange() {
        when(companyRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(company));
        when(userRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(recruiter));
        Job owned = new Job();
        owned.setId(555L);
        owned.setCompany(company);
        owned.setCreatedBy(recruiter);
        when(jobRepository.findByCreatedById(20L)).thenReturn(java.util.List.of(owned));

        service.changeCompanyMemberRole(owner, 20L, CompanyMemberRole.INTERVIEWER);

        assertSame(owner, owned.getCreatedBy());
        assertEquals(CompanyMemberRole.INTERVIEWER, recruiter.getCompanyMemberRole());
    }

    @Test
    void interviewerCanViewInterviewsButCannotManageThem() {
        assertDoesNotThrow(() -> service.assertCanViewInterviews(interviewer));
        assertThrows(IllegalArgumentException.class, () -> service.assertCanManageInterviews(interviewer));
    }

    @Test
    void ownerCannotTransferOwnerRoleThroughMemberRoleEndpoint() {
        assertThrows(IllegalArgumentException.class,
                () -> service.changeCompanyMemberRole(owner, 20L, CompanyMemberRole.OWNER));
    }
    @Test
    void canExplicitlyTransferCompanyOwnershipToActiveRecruiter() {
        when(companyRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(company));
        when(userRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(recruiter));
        when(userRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(owner));

        service.transferCompanyOwnership(owner, 20L);

        assertSame(recruiter, company.getOwner());
        assertEquals(CompanyMembershipStatus.OWNER, recruiter.getCompanyMembershipStatus());
        assertEquals(CompanyMemberRole.OWNER, recruiter.getCompanyMemberRole());
        assertEquals(CompanyMembershipStatus.ACTIVE, owner.getCompanyMembershipStatus());
        assertEquals(CompanyMemberRole.RECRUITER, owner.getCompanyMemberRole());
        verify(auditLogService).record(eq(owner), eq("TRANSFER_COMPANY_OWNERSHIP"), eq("COMPANY"), eq(1L),
                eq(owner.getFullName()), eq(recruiter.getFullName()), anyString());
    }

    @Test
    void lockingOwnerTransfersOwnershipAndRecruitmentResponsibility() {
        when(userRepository.findById(10L)).thenReturn(Optional.of(owner));
        when(userRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(owner));
        when(companyRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(company));
        when(userRepository.findActiveCompanyStaffForReplacement(eq(1L), eq(10L), any(), any()))
                .thenReturn(java.util.List.of(recruiter));
        when(jobRepository.findByCreatedById(10L)).thenReturn(java.util.List.of());
        when(interviewRepository.findByInterviewerUserIdAndStatusInOrderByScheduledAtAsc(eq(10L), any()))
                .thenReturn(java.util.List.of());

        service.lockAccount(10L, 999L);

        assertEquals(UserStatus.LOCKED, owner.getStatus());
        assertSame(recruiter, company.getOwner());
        assertEquals(CompanyMemberRole.OWNER, recruiter.getCompanyMemberRole());
        assertEquals(CompanyMembershipStatus.OWNER, recruiter.getCompanyMembershipStatus());
    }

    @Test
    void removingRecruiterReassignsOwnedJobsAndFutureInterviewsBeforeDetaching() {
        when(companyRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(company));
        when(userRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(recruiter));

        Job owned = new Job();
        owned.setId(556L);
        owned.setCompany(company);
        owned.setCreatedBy(recruiter);
        when(jobRepository.findByCreatedById(20L)).thenReturn(java.util.List.of(owned));

        Application app = new Application();
        app.setId(557L);
        app.setJob(owned);
        Interview scheduled = new Interview();
        scheduled.setId(558L);
        scheduled.setApplication(app);
        scheduled.setStatus(InterviewStatus.SCHEDULED);
        scheduled.setScheduledAt(java.time.LocalDateTime.now().plusDays(1));
        scheduled.setDurationMinutes(60);
        scheduled.setInterviewerUser(recruiter);
        when(interviewRepository.findByInterviewerUserIdAndStatusInOrderByScheduledAtAsc(eq(20L), any()))
                .thenReturn(java.util.List.of(scheduled));
        when(interviewRepository.findPotentialConflicts(eq(10L), any(), any(), any()))
                .thenReturn(java.util.List.of());
        when(userRepository.findActiveCompanyStaffForReplacement(eq(1L), eq(20L), any(), any()))
                .thenReturn(java.util.List.of(owner));

        service.removeCompanyMember(owner, 20L);

        assertSame(owner, owned.getCreatedBy());
        assertSame(owner, scheduled.getInterviewerUser());
        assertNull(recruiter.getCompany());
        assertEquals(CompanyMembershipStatus.NONE, recruiter.getCompanyMembershipStatus());
        assertNull(recruiter.getCompanyMemberRole());
        verify(auditLogService).recordForCompany(eq(owner), eq(1L), eq("REMOVE_COMPANY_MEMBER"), eq("USER"),
                eq(20L), eq(CompanyMemberRole.RECRUITER.name()), eq(CompanyMembershipStatus.NONE.name()), anyString());
    }

    @Test
    void removingMemberDetachesAccountOnlyAfterRecruitmentArtifactsCanBeReassigned() {
        when(companyRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(company));
        when(userRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(interviewer));
        when(jobRepository.findByCreatedById(30L)).thenReturn(java.util.List.of());
        when(interviewRepository.findByInterviewerUserIdAndStatusInOrderByScheduledAtAsc(eq(30L), any()))
                .thenReturn(java.util.List.of());

        service.removeCompanyMember(owner, 30L);

        assertNull(interviewer.getCompany());
        assertEquals(CompanyMembershipStatus.NONE, interviewer.getCompanyMembershipStatus());
        assertNull(interviewer.getCompanyMemberRole());
    }

    @Test
    void ownerCannotBeLockedWhenOnlyInterviewerExistsAsReplacement() {
        when(userRepository.findById(10L)).thenReturn(Optional.of(owner));
        when(companyRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(company));
        when(userRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(owner));
        when(userRepository.findActiveCompanyStaffForReplacement(eq(1L), eq(10L),
                eq(java.util.List.of(CompanyMembershipStatus.ACTIVE)),
                eq(java.util.List.of(CompanyMemberRole.RECRUITER))))
                .thenReturn(java.util.List.of());

        assertThrows(IllegalArgumentException.class, () -> service.lockAccount(10L, 999L));
        assertEquals(UserStatus.ACTIVE, owner.getStatus());
        assertSame(owner, company.getOwner());
    }

    @Test
    void ownerCannotBeLockedWhenNoReplacementExists() {
        when(userRepository.findById(10L)).thenReturn(Optional.of(owner));
        when(companyRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(company));
        when(userRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(owner));
        when(userRepository.findActiveCompanyStaffForReplacement(eq(1L), eq(10L), any(), any()))
                .thenReturn(java.util.List.of());

        assertThrows(IllegalArgumentException.class, () -> service.lockAccount(10L, 999L));
        assertEquals(UserStatus.ACTIVE, owner.getStatus());
        assertSame(owner, company.getOwner());
    }

}
