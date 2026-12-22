package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import vn.chuyennghe.common.exception.BadRequestException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class S3FileStorageServiceTest {

    private final S3Client s3 = mock(S3Client.class);
    private final S3FileStorageService service = new S3FileStorageService(s3, "test-bucket");

    @Test
    void storesPdfUnderCvPrefixWithUuidKey() {
        MockMultipartFile file = new MockMultipartFile("cv", "my CV.pdf", "application/pdf", "%PDF-1.7\nhello".getBytes());

        FileStorageService.StoredFile stored = service.storeCandidateCv(file);

        assertEquals("my CV.pdf", stored.originalName());
        assertTrue(stored.storedPath().matches("cv/[0-9a-f-]{36}\\.pdf"), stored.storedPath());
        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(request.capture(), any(RequestBody.class));
        assertEquals("test-bucket", request.getValue().bucket());
        assertEquals(stored.storedPath(), request.getValue().key());
        assertEquals("application/pdf", request.getValue().contentType());
    }

    @Test
    void rejectsNonPdfWithoutTouchingS3() {
        MockMultipartFile file = new MockMultipartFile("cv", "cv.pdf", "application/pdf", "not a pdf".getBytes());

        assertThrows(BadRequestException.class, () -> service.storeCandidateCv(file));
        verifyNoInteractions(s3);
    }

    @Test
    void refusesToLoadOrDeleteKeysOutsideManagedPrefixes() {
        assertThrows(BadRequestException.class, () -> service.load("secrets/db.txt"));
        assertThrows(BadRequestException.class, () -> service.load("cv/../secrets/db.txt"));
        assertThrows(BadRequestException.class, () -> service.loadImage("cv/abc.pdf"));

        service.deleteQuietly("secrets/db.txt");
        service.deleteQuietly("cv/../x.pdf");

        verifyNoInteractions(s3);
    }

    @Test
    void loadImageExposesFilenameSoControllerCanDetectPng() {
        when(s3.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenReturn(ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), new byte[]{1, 2, 3}));

        var resource = service.loadImage("avatars/abc.png");

        assertEquals("abc.png", resource.getFilename());
    }

    @Test
    void missingObjectIsReportedAsBadRequest() {
        when(s3.getObjectAsBytes(any(GetObjectRequest.class))).thenThrow(NoSuchKeyException.builder().build());

        assertThrows(BadRequestException.class, () -> service.load("cv/missing.pdf"));
    }

    @Test
    void copyForApplicationOnlyCopiesCandidateCvs() {
        String target = service.copyForApplication("cv/source.pdf", 7L);

        assertEquals("application-cv/application-7.pdf", target);
        verify(s3).headObject(any(HeadObjectRequest.class));
        ArgumentCaptor<CopyObjectRequest> request = ArgumentCaptor.forClass(CopyObjectRequest.class);
        verify(s3).copyObject(request.capture());
        assertEquals("cv/source.pdf", request.getValue().sourceKey());
        assertEquals(target, request.getValue().destinationKey());

        assertNull(service.copyForApplication("avatars/x.png", 7L));
        assertNull(service.copyForApplication("../cv/source.pdf", 7L));
        verifyNoMoreInteractions(s3);
    }

    @Test
    void deleteQuietlyDeletesManagedObject() {
        service.deleteQuietly("avatars/old.jpg");

        ArgumentCaptor<DeleteObjectRequest> request = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3).deleteObject(request.capture());
        assertEquals("avatars/old.jpg", request.getValue().key());
    }
}
