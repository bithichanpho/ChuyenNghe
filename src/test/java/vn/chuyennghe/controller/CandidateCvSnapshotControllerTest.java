package vn.chuyennghe.controller;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.core.Authentication;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.service.*;

import java.time.Clock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CandidateCvSnapshotControllerTest {

    @Test
    void candidateDownloadsApplicationSnapshotNotCurrentProfileCv() {
        Fixture fixture = fixture();
        Application application = application(fixture.candidate, "snapshot-v1-path", "CV_v1.pdf");
        when(fixture.applications.findByIdForCandidate(7L, fixture.candidate)).thenReturn(application);
        when(fixture.files.load("snapshot-v1-path")).thenReturn(new ByteArrayResource("PDF-v1".getBytes()));

        var response = fixture.controller.downloadApplicationCv(7L, false, fixture.auth);

        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getHeaders().getFirst("Content-Disposition").contains("CV_v1.pdf"));
        verify(fixture.files).load("snapshot-v1-path");
        verify(fixture.files, never()).load("current-profile-v2-path");
    }

    @Test
    void candidateCannotDownloadAnotherCandidatesSnapshot() {
        Fixture fixture = fixture();
        when(fixture.applications.findByIdForCandidate(8L, fixture.candidate))
                .thenThrow(new BadRequestException("Bạn không có quyền thao tác đơn này."));

        assertThrows(BadRequestException.class,
                () -> fixture.controller.downloadApplicationCv(8L, false, fixture.auth));
        verifyNoInteractions(fixture.files);
    }

    @Test
    void missingSnapshotFileReturnsNotFoundWithoutExposingPath() {
        Fixture fixture = fixture();
        Application application = application(fixture.candidate, "C:/internal/secret/application-7.pdf", "CV.pdf");
        when(fixture.applications.findByIdForCandidate(7L, fixture.candidate)).thenReturn(application);
        when(fixture.files.load(application.getSnapshotCvStoredPath()))
                .thenThrow(new BadRequestException("File không còn tồn tại trên máy chủ."));

        ResourceNotFoundException error = assertThrows(ResourceNotFoundException.class,
                () -> fixture.controller.downloadApplicationCv(7L, false, fixture.auth));
        assertFalse(error.getMessage().contains("C:/internal"));
    }

    private Application application(User candidate, String path, String name) {
        Application application = new Application();
        application.setId(7L);
        application.setCandidate(candidate);
        application.setSnapshotCvStoredPath(path);
        application.setSnapshotCvOriginalName(name);
        return application;
    }

    private Fixture fixture() {
        UserService users = mock(UserService.class);
        ApplicationService applications = mock(ApplicationService.class);
        FileStorageService files = mock(FileStorageService.class);
        User candidate = new User("candidate@example.com", "hash", "Candidate", Role.CANDIDATE);
        candidate.setId(10L);
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(candidate.getEmail());
        when(users.findByEmail(candidate.getEmail())).thenReturn(candidate);
        CandidateController controller = new CandidateController(users, mock(JobService.class), applications,
                mock(CandidateProfileService.class), mock(SavedJobService.class), files,
                mock(OfferService.class), mock(InterviewService.class), Clock.systemDefaultZone());
        return new Fixture(controller, applications, files, candidate, auth);
    }

    private record Fixture(CandidateController controller, ApplicationService applications,
                           FileStorageService files, User candidate, Authentication auth) { }
}
