package vn.chuyennghe.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkException;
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

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Lưu CV và ảnh đại diện trên Amazon S3 (profile {@code aws}).
 *
 * <p>Giữ nguyên các đảm bảo của bản local: kiểm tra nội dung tệp ({@link FileValidation}), tên đối tượng
 * là UUID do hệ thống sinh, chỉ đọc/xoá các object nằm trong ba "thư mục" cv/, application-cv/, avatars/
 * (whitelist thay cho whitelist root), và xoá object khi transaction rollback / sau khi commit.
 * Bucket là private; ứng dụng đọc object bằng IAM instance profile (LabRole) rồi trả về cho người dùng đã được phân quyền.
 */
@Service
@Profile("aws")
@Slf4j
public class S3FileStorageService implements FileStorageService {

    static final String CV_PREFIX = "cv/";
    static final String APPLICATION_CV_PREFIX = "application-cv/";
    static final String AVATAR_PREFIX = "avatars/";
    private static final Pattern MANAGED_KEY = Pattern.compile("^(cv|application-cv|avatars)/[A-Za-z0-9._-]{1,120}$");

    private final S3Client s3;
    private final String bucket;

    public S3FileStorageService(S3Client s3, @Value("${app.storage.s3.bucket}") String bucket) {
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("Thiếu cấu hình app.storage.s3.bucket (APP_S3_BUCKET).");
        }
        this.s3 = s3;
        this.bucket = bucket;
    }

    @Override
    public StoredFile storeCandidateCv(MultipartFile file) {
        FileValidation.validatePdf(file);
        String original = FileValidation.sanitizeOriginalName(file.getOriginalFilename());
        String key = CV_PREFIX + UUID.randomUUID() + ".pdf";
        put(key, file, "application/pdf");
        registerDeleteOnRollback(key);
        return new StoredFile(original, key);
    }

    @Override
    public StoredFile storeAvatar(MultipartFile file) {
        FileValidation.validateAvatar(file);
        String original = FileValidation.sanitizeOriginalName(file.getOriginalFilename());
        boolean png = original.toLowerCase(Locale.ROOT).endsWith(".png");
        String key = AVATAR_PREFIX + UUID.randomUUID() + (png ? ".png" : ".jpg");
        put(key, file, png ? "image/png" : "image/jpeg");
        registerDeleteOnRollback(key);
        return new StoredFile(original, key);
    }

    @Override
    public StoredFile storeApplicationCv(MultipartFile file, Long applicationId) {
        if (applicationId == null || applicationId <= 0) {
            throw new BadRequestException("Thiếu mã đơn ứng tuyển hợp lệ.");
        }
        FileValidation.validatePdf(file);
        String original = FileValidation.sanitizeOriginalName(file.getOriginalFilename());
        String key = APPLICATION_CV_PREFIX + "application-" + applicationId + ".pdf";
        put(key, file, "application/pdf");
        registerDeleteOnRollback(key);
        return new StoredFile(original, key);
    }

    @Override
    public String copyForApplication(String sourcePath, Long applicationId) {
        if (sourcePath == null || sourcePath.isBlank() || applicationId == null || applicationId <= 0) return null;
        // Snapshot chỉ được copy từ CV gốc của candidate (cv/), không cho copy object tuỳ ý.
        if (!isManagedKey(sourcePath) || !sourcePath.startsWith(CV_PREFIX)) return null;
        String target = APPLICATION_CV_PREFIX + "application-" + applicationId + ".pdf";
        try {
            s3.headObject(HeadObjectRequest.builder().bucket(bucket).key(sourcePath).build());
            s3.copyObject(CopyObjectRequest.builder()
                    .sourceBucket(bucket).sourceKey(sourcePath)
                    .destinationBucket(bucket).destinationKey(target)
                    .build());
            registerDeleteOnRollback(target);
            return target;
        } catch (NoSuchKeyException ex) {
            return null;
        } catch (SdkException ex) {
            if (isNotFound(ex)) return null;
            log.warn("Không thể snapshot CV cho application #{}", applicationId, ex);
            throw new BadRequestException("Không thể tạo bản snapshot CV cho đơn ứng tuyển.");
        }
    }

    @Override
    public Resource load(String storedPath) {
        return read(storedPath, "File CV không còn tồn tại trên máy chủ.", CV_PREFIX, APPLICATION_CV_PREFIX);
    }

    @Override
    public Resource loadImage(String storedPath) {
        return read(storedPath, "Ảnh đại diện không còn tồn tại trên máy chủ.", AVATAR_PREFIX);
    }

    @Override
    public void deleteQuietly(String storedPath) {
        if (storedPath == null || storedPath.isBlank() || !isManagedKey(storedPath)) return;
        try {
            s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(storedPath).build());
        } catch (RuntimeException ex) {
            log.warn("Không thể xoá object S3 {}", storedPath, ex);
        }
    }

    @Override
    public void deleteAfterCommit(String storedPath) {
        if (storedPath == null || storedPath.isBlank()) return;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteQuietly(storedPath);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deleteQuietly(storedPath);
            }
        });
    }

    @Override
    public void registerDeleteOnRollback(String storedPath) {
        if (storedPath == null || storedPath.isBlank() || !TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) deleteQuietly(storedPath);
            }
        });
    }

    // ------------------------------------------------------------------ nội bộ

    private void put(String key, MultipartFile file, String contentType) {
        try (InputStream in = file.getInputStream()) {
            s3.putObject(PutObjectRequest.builder()
                            .bucket(bucket).key(key).contentType(contentType).build(),
                    RequestBody.fromInputStream(in, file.getSize()));
        } catch (IOException ex) {
            throw new BadRequestException("Không thể đọc tệp tải lên.");
        } catch (SdkException ex) {
            log.error("Không thể ghi object S3 {}", key, ex);
            throw new BadRequestException("Không thể lưu tệp lên kho lưu trữ đám mây.");
        }
    }

    private Resource read(String key, String notFoundMessage, String... allowedPrefixes) {
        if (key == null || key.isBlank() || !isManagedKey(key) || !startsWithAny(key, allowedPrefixes)) {
            throw new BadRequestException("File không thuộc khu vực lưu trữ được phép.");
        }
        try {
            ResponseBytes<GetObjectResponse> bytes = s3.getObjectAsBytes(
                    GetObjectRequest.builder().bucket(bucket).key(key).build());
            return new KeyedByteArrayResource(bytes.asByteArray(), key.substring(key.lastIndexOf('/') + 1));
        } catch (NoSuchKeyException ex) {
            throw new BadRequestException(notFoundMessage);
        } catch (SdkException ex) {
            if (isNotFound(ex)) throw new BadRequestException(notFoundMessage);
            log.error("Không thể đọc object S3 {}", key, ex);
            throw new BadRequestException("Không thể đọc tệp từ kho lưu trữ đám mây.");
        }
    }

    private static boolean isManagedKey(String key) {
        return !key.contains("..") && MANAGED_KEY.matcher(key).matches();
    }

    private static boolean startsWithAny(String key, String... prefixes) {
        for (String p : prefixes) if (key.startsWith(p)) return true;
        return false;
    }

    private static boolean isNotFound(SdkException ex) {
        return ex instanceof software.amazon.awssdk.awscore.exception.AwsServiceException ase && ase.statusCode() == 404;
    }

    /** ByteArrayResource có filename — controller dùng tên file để đoán loại ảnh (png/jpg). */
    private static final class KeyedByteArrayResource extends ByteArrayResource {
        private final String filename;

        KeyedByteArrayResource(byte[] bytes, String filename) {
            super(bytes);
            this.filename = filename;
        }

        @Override
        public String getFilename() {
            return filename;
        }
    }
}
