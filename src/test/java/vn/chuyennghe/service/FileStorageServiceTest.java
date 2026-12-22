package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import vn.chuyennghe.common.exception.BadRequestException;

import java.nio.file.Path;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class FileStorageServiceTest {

    @TempDir Path tempDir;

    @Test
    void storesValidPdfWithSafeUuidName() {
        LocalFileStorageService service = new LocalFileStorageService(tempDir.resolve("cv").toString(), tempDir.resolve("avatars").toString());
        byte[] pdf = "%PDF-1.7\nhello".getBytes();
        MockMultipartFile file = new MockMultipartFile("cv", "my CV.pdf", "application/pdf", pdf);

        FileStorageService.StoredFile stored = service.storeCandidateCv(file);

        assertEquals("my CV.pdf", stored.originalName());
        assertTrue(stored.storedPath().endsWith(".pdf"));
        assertNotEquals("my CV.pdf", Path.of(stored.storedPath()).getFileName().toString());
        assertTrue(Path.of(stored.storedPath()).toFile().exists());
    }

    @Test
    void storesRealPngAndChecksMagicBytes() {
        LocalFileStorageService service = new LocalFileStorageService(tempDir.resolve("cv").toString(), tempDir.resolve("avatars").toString());
        byte[] png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", png);

        FileStorageService.StoredFile stored = service.storeAvatar(file);

        assertTrue(stored.storedPath().endsWith(".png"));
        assertTrue(Path.of(stored.storedPath()).toFile().exists());
    }

    @Test
    void rejectsImageWhoseExtensionDoesNotMatchContent() {
        LocalFileStorageService service = new LocalFileStorageService(tempDir.resolve("cv").toString(), tempDir.resolve("avatars").toString());
        MockMultipartFile file = new MockMultipartFile("avatar", "avatar.png", "image/png", "%PDF-1.7".getBytes());

        assertThrows(BadRequestException.class, () -> service.storeAvatar(file));
    }

    @Test
    void refusesToLoadFileOutsideManagedStorageRoots() throws Exception {
        LocalFileStorageService service = new LocalFileStorageService(tempDir.resolve("cv").toString(), tempDir.resolve("avatars").toString());
        Path outside = tempDir.resolve("secret.pdf");
        java.nio.file.Files.writeString(outside, "%PDF-1.7");

        assertThrows(BadRequestException.class, () -> service.load(outside.toString()));
    }

    @Test
    void deleteQuietlyDoesNotDeleteOutsideStorage() throws Exception {
        LocalFileStorageService service = new LocalFileStorageService(tempDir.resolve("cv").toString(), tempDir.resolve("avatars").toString());
        Path outside = tempDir.resolve("do-not-delete.txt");
        java.nio.file.Files.writeString(outside, "keep");

        service.deleteQuietly(outside.toString());

        assertTrue(java.nio.file.Files.exists(outside));
    }

    @Test
    void rejectsFakePdfEvenWhenExtensionIsPdf() {
        LocalFileStorageService service = new LocalFileStorageService(tempDir.resolve("cv").toString(), tempDir.resolve("avatars").toString());
        MockMultipartFile file = new MockMultipartFile("cv", "fake.pdf", "application/pdf", "not a pdf".getBytes());

        assertThrows(BadRequestException.class, () -> service.storeCandidateCv(file));
    }
}
