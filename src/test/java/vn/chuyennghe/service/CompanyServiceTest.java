package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ConflictException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.ICompanyRepository;
import vn.chuyennghe.repository.IUserRepository;

import java.time.*;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CompanyServiceTest {
    private final ICompanyRepository companies = mock(ICompanyRepository.class);
    private final IUserRepository users = mock(IUserRepository.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-10-02T00:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    private final CompanyService service = new CompanyService(companies, users, audit, clock);

    @Test void foundedYearUsesCurrentBusinessYearBounds() {
        assertEquals("2020", service.validateFoundedYear("2020"));
        FieldValidationException tooEarly = assertThrows(FieldValidationException.class, () -> service.validateFoundedYear("0000"));
        FieldValidationException future = assertThrows(FieldValidationException.class, () -> service.validateFoundedYear("2027"));
        assertThrows(BadRequestException.class, () -> service.validateFoundedYear("20x6"));
        assertEquals("foundedYear", tooEarly.getField());
        assertEquals("foundedYear", future.getField());
    }

    @Test void staleCompanyFormCannotOverwriteNewerVersion() {
        Company company = new Company(); company.setId(1L); company.setName("OpenAI"); company.setVerified(true); company.setVersion(4);
        User owner = new User("owner@example.com", "hash", "Owner", Role.EMPLOYER); owner.setId(9L);
        owner.setEmailVerified(true); owner.setStatus(UserStatus.ACTIVE); owner.setCompany(company);
        owner.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER); owner.setCompanyMemberRole(CompanyMemberRole.OWNER);
        company.setOwner(owner);
        when(companies.findById(1L)).thenReturn(Optional.of(company));

        assertThrows(ConflictException.class, () -> service.updateForEmployer(owner, "Tech", "10", "HCM",
                "2020", "new", null, null, null, 3L));
        assertNull(company.getSector());
        verifyNoInteractions(audit);
    }

    @Test void missingCompanyVersionCannotBypassOptimisticLock() {
        Company company = new Company(); company.setId(1L); company.setName("OpenAI"); company.setVerified(true); company.setVersion(4);
        User owner = new User("owner@example.com", "hash", "Owner", Role.EMPLOYER); owner.setId(9L);
        owner.setEmailVerified(true); owner.setStatus(UserStatus.ACTIVE); owner.setCompany(company);
        owner.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER); owner.setCompanyMemberRole(CompanyMemberRole.OWNER);
        company.setOwner(owner);
        when(companies.findById(1L)).thenReturn(Optional.of(company));

        assertThrows(ConflictException.class, () -> service.updateForEmployer(owner, "Tech", "10", "HCM",
                "2020", "new", null, null, null, null));
    }

    @Test void companyNameNormalizationIsCaseInsensitiveAndStable() {
        assertEquals(CompanyService.normalizeName("  OpenAI  "), CompanyService.normalizeName("OPENAI"));
    }

    @Test void galleryAcceptsSafeImageFilenameAndRejectsPathsOrUnsupportedExtensions() {
        Company company = new Company(); company.setId(1L); company.setName("OpenAI"); company.setVerified(true); company.setVersion(4);
        User owner = new User("owner@example.com", "hash", "Owner", Role.EMPLOYER); owner.setId(9L);
        owner.setEmailVerified(true); owner.setStatus(UserStatus.ACTIVE); owner.setCompany(company);
        owner.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER); owner.setCompanyMemberRole(CompanyMemberRole.OWNER);
        company.setOwner(owner);
        when(companies.findById(1L)).thenReturn(Optional.of(company));

        service.updateForEmployer(owner, null, null, null, null, null, null,
                "  team-photo.webp  ", "office.JPG", 4L);
        assertEquals("team-photo.webp", company.getGallery1());
        assertEquals("office.JPG", company.getGallery2());

        for (String invalid : new String[]{"../secret.png", "folder/photo.jpg", "folder\\photo.jpg", "payload.svg"}) {
            FieldValidationException error = assertThrows(FieldValidationException.class,
                    () -> service.updateForEmployer(owner, null, null, null, null, null, null,
                            invalid, null, 4L));
            assertEquals("gallery1", error.getField());
        }
    }
}
