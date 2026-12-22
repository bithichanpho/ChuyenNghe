package vn.chuyennghe.service;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

/**
 * Hợp đồng lưu trữ tệp (CV, ảnh đại diện) của hệ thống.
 *
 * <ul>
 *   <li>{@link LocalFileStorageService}: ổ đĩa máy chủ — mặc định khi chạy local và khi test.</li>
 *   <li>{@link S3FileStorageService}: Amazon S3 — bật bằng Spring profile {@code aws}.</li>
 * </ul>
 * {@code storedPath} lưu trong cơ sở dữ liệu là đường dẫn tuyệt đối (local) hoặc S3 object key (aws);
 * Controller/Service gọi qua interface nên không cần biết nơi lưu thật sự.
 */
public interface FileStorageService {

    StoredFile storeCandidateCv(MultipartFile file);

    StoredFile storeAvatar(MultipartFile file);

    StoredFile storeApplicationCv(MultipartFile file, Long applicationId);

    /** Sao chép CV gốc của ứng viên thành snapshot gắn với đơn ứng tuyển; trả về null nếu CV gốc không còn. */
    String copyForApplication(String sourcePath, Long applicationId);

    Resource load(String storedPath);

    Resource loadImage(String storedPath);

    void deleteQuietly(String storedPath);

    void deleteAfterCommit(String storedPath);

    void registerDeleteOnRollback(String storedPath);

    record StoredFile(String originalName, String storedPath) {}
}
