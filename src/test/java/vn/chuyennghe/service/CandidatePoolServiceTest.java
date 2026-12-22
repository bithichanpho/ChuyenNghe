package vn.chuyennghe.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.ICompanyTalentPoolRepository;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static vn.chuyennghe.service.TestData.*;

@ExtendWith(MockitoExtension.class)
class CandidatePoolServiceTest {

    @Mock ICompanyTalentPoolRepository repository;
    @Mock IApplicationRepository applicationRepository;
    @Mock UserService userService;
    @Mock AuditLogService auditLogService;
    @org.mockito.Spy java.time.Clock clock = java.time.Clock.systemDefaultZone();
    @InjectMocks CandidatePoolService service;

    Company company;
    User employer;
    User candidate;
    Application application;

    @BeforeEach
    void setUp() {
        company = company(1);
        employer = employer(20, company, UserStatus.ACTIVE);
        candidate = user(30, Role.CANDIDATE);
        application = new Application();
        application.setId(100L);
        application.setCandidate(candidate);
        application.setJob(job(50, company, JobStatus.ACTIVE));
        when(applicationRepository.findById(100L)).thenReturn(Optional.of(application));
        doNothing().when(userService).assertCanManageCompany(employer);
    }

    @Test
    void togglesShortlistAndFavoriteOnApplication() {
        service.toggleShortlist(employer, 100L);
        service.toggleFavorite(employer, 100L);
        assertTrue(application.isShortlisted());
        assertTrue(application.isFavorite());
    }

    @Test
    void togglesTalentPoolEntry() {
        when(repository.findByCompanyIdAndCandidateId(1L, 30L)).thenReturn(Optional.empty());
        when(repository.save(any(CompanyTalentPoolEntry.class))).thenAnswer(inv -> inv.getArgument(0));
        assertTrue(service.toggle(employer, 100L));
        verify(repository).save(any(CompanyTalentPoolEntry.class));
    }
}
