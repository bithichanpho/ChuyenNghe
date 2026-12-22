package vn.chuyennghe.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.context.ApplicationEventPublisher;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.event.CandidateAccountLockedEvent;
import vn.chuyennghe.dto.request.RegisterRequest;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.ICandidateProfileRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.repository.ICompanyRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.security.AuthRateLimitService;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static vn.chuyennghe.service.TestData.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserServiceTest {

    @Mock IUserRepository userRepository;
    @Mock ICandidateProfileRepository candidateProfileRepository;
    @Mock ICompanyRepository companyRepository;
    @Mock IJobRepository jobRepository;
    @Mock IInterviewRepository interviewRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock CompanyService companyService;
    @Mock AuditLogService auditLogService;
    @Mock NotificationService notificationService;
    @Mock EmailVerificationService emailVerificationService;
    @Mock AuthRateLimitService authRateLimitService;
    @Mock FileStorageService fileStorageService;
    @Mock ApplicationEventPublisher eventPublisher;
    @org.mockito.Spy java.time.Clock clock = java.time.Clock.fixed(
            java.time.Instant.parse("2026-10-03T17:30:00Z"), java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
    @InjectMocks UserService service;

    User admin;

    @BeforeEach
    void setUp() {
        admin = user(1, Role.ADMIN);
        when(userRepository.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(passwordEncoder.encode(any())).thenReturn("hashed");
    }

    private RegisterRequest form(Role role, String companyName) {
        RegisterRequest f = new RegisterRequest();
        f.setFullName("Nguyễn Văn A");
        f.setEmail("  A@Example.com ");
        f.setPassword("12345678");
        f.setConfirmPassword("12345678");
        f.setRole(role);
        f.setCompanyName(companyName);
        return f;
    }

    private User target(long id, Role role, UserStatus status) {
        User u = user(id, role);
        u.setStatus(status);
        when(userRepository.findById(id)).thenReturn(Optional.of(u));
        when(userRepository.findByIdForUpdate(id)).thenReturn(Optional.of(u));
        return u;
    }

    @Test
    void candidateRegistrationCreatesEmptyProfileAndNormalizesEmail() {
        User u = service.register(form(Role.CANDIDATE, null));
        assertEquals("a@example.com", u.getEmail());
        assertEquals(UserStatus.ACTIVE, u.getStatus());
        assertFalse(u.isEmailVerified());
        assertEquals(java.time.LocalDateTime.of(2026, 10, 4, 0, 30), u.getTermsAcceptedAt());
        assertEquals(vn.chuyennghe.common.legal.LegalConsentVersions.TERMS, u.getTermsVersion());
        assertEquals(vn.chuyennghe.common.legal.LegalConsentVersions.PRIVACY, u.getPrivacyVersion());
        verify(candidateProfileRepository).save(any(CandidateProfile.class));
        verify(emailVerificationService).issueAndSend(u);
    }

    @Test
    void cannotRegisterAsAdmin() {
        User u = service.register(form(Role.ADMIN, null));
        assertEquals(Role.CANDIDATE, u.getRole());
    }

    @Test
    void duplicateEmailIsRejected() {
        when(userRepository.existsByEmail("a@example.com")).thenReturn(true);
        assertThrows(BadRequestException.class, () -> service.register(form(Role.CANDIDATE, null)));
        verify(userRepository).existsByEmail("a@example.com");
    }

    @Test
    void employerCanRegisterWithoutCompanyAndFinishSetupLater() {
        User u = service.register(form(Role.EMPLOYER, null));
        assertEquals(Role.EMPLOYER, u.getRole());
        assertEquals(UserStatus.PENDING_VERIFICATION, u.getStatus());
        assertNull(u.getCompany());
    }

    @Test
    void employerRegistrationCanAttachExistingOrCreateCompany() {
        Company c = company(5);
        User owner = employer(99, c, UserStatus.ACTIVE);
        c.setOwner(owner);
        when(companyService.findByName("Sông Cái")).thenReturn(Optional.of(c));
        User u = service.register(form(Role.EMPLOYER, "  Sông Cái  "));
        assertEquals(UserStatus.PENDING_VERIFICATION, u.getStatus());
        assertEquals(CompanyMembershipStatus.PENDING, u.getCompanyMembershipStatus());
        assertSame(c, u.getCompany());
        verify(companyService).findByName("Sông Cái");
        verifyNoInteractions(notificationService);
    }

    @Test
    void adminCannotLockSelfOrAnotherAdmin() {
        assertThrows(BadRequestException.class, () -> service.lockAccount(1L, admin.getId()));
        target(2, Role.ADMIN, UserStatus.ACTIVE);
        assertThrows(BadRequestException.class, () -> service.lockAccount(2L, admin.getId()));
    }

    @Test
    void lockCandidatePublishesPipelineTerminationEventAndRemembersPreviousStatus() {
        User c = target(10, Role.CANDIDATE, UserStatus.ACTIVE);
        service.lockAccount(10L, admin.getId());
        assertEquals(UserStatus.LOCKED, c.getStatus());
        assertEquals(UserStatus.ACTIVE, c.getStatusBeforeLock());
        ArgumentCaptor<CandidateAccountLockedEvent> eventCaptor = ArgumentCaptor.forClass(CandidateAccountLockedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        CandidateAccountLockedEvent lockedEvent = eventCaptor.getValue();
        assertEquals(10L, lockedEvent.candidateId());
        assertEquals(admin.getId(), lockedEvent.actorId());
    }

    @Test
    void lockEmployerAlsoRemembersVerificationState() {
        Company c = company(5);
        User e = target(20, Role.EMPLOYER, UserStatus.PENDING_VERIFICATION);
        e.setCompany(c);
        e.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        e.setCompanyMemberRole(CompanyMemberRole.RECRUITER);
        c.setOwner(employer(99, c, UserStatus.ACTIVE));
        when(companyRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(c));
        service.lockAccount(20L, admin.getId());
        assertEquals(UserStatus.LOCKED, e.getStatus());
        assertEquals(UserStatus.PENDING_VERIFICATION, e.getStatusBeforeLock());
    }

    @Test
    void cannotLockTwice() {
        target(10, Role.CANDIDATE, UserStatus.LOCKED);
        assertThrows(BadRequestException.class, () -> service.lockAccount(10L, admin.getId()));
    }

    @Test
    void unlockRestoresPreviousStatusWithoutImplicitVerification() {
        User e = target(20, Role.EMPLOYER, UserStatus.PENDING_VERIFICATION);
        e.setCompany(company(5));
        e.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        e.setCompanyMemberRole(CompanyMemberRole.RECRUITER);
        e.getCompany().setOwner(employer(99, e.getCompany(), UserStatus.ACTIVE));
        when(companyRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(e.getCompany()));
        service.lockAccount(20L, admin.getId());
        service.unlockAccount(20L);
        assertEquals(UserStatus.PENDING_VERIFICATION, e.getStatus());
        assertNull(e.getStatusBeforeLock());
    }

    @Test
    void unlockWithoutHistoryUsesCompanyVerification() {
        User unverified = target(21, Role.EMPLOYER, UserStatus.LOCKED);
        unverified.setCompany(company(5));
        unverified.setEmailVerified(false);
        service.unlockAccount(21L);
        assertEquals(UserStatus.PENDING_VERIFICATION, unverified.getStatus());

        User verified = target(22, Role.EMPLOYER, UserStatus.LOCKED);
        Company c = company(6);
        c.setVerified(true);
        verified.setCompany(c);
        service.unlockAccount(22L);
        assertEquals(UserStatus.ACTIVE, verified.getStatus());

        User cand = target(23, Role.CANDIDATE, UserStatus.LOCKED);
        service.unlockAccount(23L);
        assertEquals(UserStatus.ACTIVE, cand.getStatus());
    }

    @Test
    void unlockRequiresLockedAccount() {
        target(10, Role.CANDIDATE, UserStatus.ACTIVE);
        assertThrows(BadRequestException.class, () -> service.unlockAccount(10L));
    }

    @Test
    void verifyActivatesPendingEmployerAndCompany() {
        User e = target(20, Role.EMPLOYER, UserStatus.PENDING_VERIFICATION);
        Company c = company(5);
        c.setOwner(e);
        e.setCompany(c);
        e.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
        e.setEmailVerified(true);
        service.verifyAccount(20L);
        assertEquals(UserStatus.ACTIVE, e.getStatus());
        assertTrue(c.isVerified());
    }

    @Test
    void verificationEligibilityExplainsBlockingRuleAndAllowsEligibleOwner() {
        User e = target(20, Role.EMPLOYER, UserStatus.PENDING_VERIFICATION);
        Company c = company(5);
        c.setOwner(e);
        e.setCompany(c);
        e.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
        e.setEmailVerified(false);

        UserService.VerificationEligibility blocked = service.verificationEligibility(e);
        assertFalse(blocked.canVerify());
        assertTrue(blocked.reason().contains("Email"));

        e.setEmailVerified(true);
        UserService.VerificationEligibility eligible = service.verificationEligibility(e);
        assertTrue(eligible.canVerify());
        assertNull(eligible.reason());
    }

    @Test
    void verifyOnlyAppliesToPendingEmployersWithCompany() {
        target(10, Role.CANDIDATE, UserStatus.ACTIVE);
        assertThrows(BadRequestException.class, () -> service.verifyAccount(10L));

        User active = target(20, Role.EMPLOYER, UserStatus.ACTIVE);
        active.setCompany(company(5));
        assertThrows(BadRequestException.class, () -> service.verifyAccount(20L));

        User locked = target(21, Role.EMPLOYER, UserStatus.LOCKED);
        locked.setCompany(company(6));
        assertThrows(BadRequestException.class, () -> service.verifyAccount(21L));

        target(22, Role.EMPLOYER, UserStatus.PENDING_VERIFICATION);
        assertThrows(BadRequestException.class, () -> service.verifyAccount(22L));
    }

    @Test
    void attachCompanyActivatesOnlyWhenCompanyIsVerified() {
        User e = target(30, Role.EMPLOYER, UserStatus.PENDING_VERIFICATION);
        Company c = company(30);
        User owner = employer(930, c, UserStatus.ACTIVE);
        c.setOwner(owner);
        when(companyService.findById(30L)).thenReturn(c);
        service.attachCompany(e, 30L);
        assertSame(c, e.getCompany());
        assertEquals(UserStatus.PENDING_VERIFICATION, e.getStatus());

        User e2 = target(31, Role.EMPLOYER, UserStatus.PENDING_VERIFICATION);
        Company verified = company(31);
        verified.setVerified(true);
        User owner2 = employer(931, verified, UserStatus.ACTIVE);
        verified.setOwner(owner2);
        when(companyService.findById(31L)).thenReturn(verified);
        service.attachCompany(e2, 31L);
        assertEquals(UserStatus.PENDING_VERIFICATION, e2.getStatus());
    }
}
