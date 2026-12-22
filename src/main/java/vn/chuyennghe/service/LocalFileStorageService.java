package vn.chuyennghe.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import vn.chuyennghe.common.exception.BadRequestException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.UUID;

/**
 * File storage trên ổ đĩa local (mặc định khi chạy máy cá nhân / test). Chặn đọc/xoá ngoài các thư mục
 * storage mà ứng dụng quản lý. Profile "aws" dùng {@link S3FileStorageService} thay thế.
 */
@Service
@Profile("!aws")
@Slf4j
public class LocalFileStorageService implements FileStorageService {


    private final Path cvRoot;
    private final Path applicationCvRoot;
    private final Path avatarRoot;

    public LocalFileStorageService(@Value("${app.storage.cv-dir:uploads/cv}") String cvDir,
                               @Value("${app.storage.avatar-dir:uploads/avatars}") String avatarDir) {
        this.cvRoot = Paths.get(cvDir).toAbsolutePath().normalize();
        this.applicationCvRoot = this.cvRoot.resolveSibling("application-cv").toAbsolutePath().normalize();
        this.avatarRoot = Paths.get(avatarDir).toAbsolutePath().normalize();
        validateConfiguredRoots();
        try {
            Files.createDirectories(cvRoot);
            Files.createDirectories(applicationCvRoot);
            Files.createDirectories(avatarRoot);
        } catch (IOException ex) {
            throw new IllegalStateException("Không thể tạo thư mục lưu tệp.", ex);
        }
    }

    @Override
    public StoredFile storeCandidateCv(MultipartFile file) {
        FileValidation.validatePdf(file);
        String original = FileValidation.sanitizeOriginalName(file.getOriginalFilename());
        Path target = safeGeneratedTarget(cvRoot, UUID.randomUUID() + ".pdf");
        write(file, target);
        registerDeleteOnRollback(target.toString());
        return new StoredFile(original, target.toString());
    }

    @Override
    public StoredFile storeAvatar(MultipartFile file) {
        FileValidation.validateAvatar(file);
        String original = FileValidation.sanitizeOriginalName(file.getOriginalFilename());
        String extension = original.toLowerCase(Locale.ROOT).endsWith(".png") ? ".png" : ".jpg";
        Path target = safeGeneratedTarget(avatarRoot, UUID.randomUUID() + extension);
        write(file, target);
        registerDeleteOnRollback(target.toString());
        return new StoredFile(original, target.toString());
    }

    @Override
    public Resource loadImage(String storedPath) {
        Path path = requireExistingPath(storedPath, "Ảnh đại diện không còn tồn tại trên máy chủ.", avatarRoot);
        try {
            return new UrlResource(path.toUri());
        } catch (IOException ex) {
            throw new BadRequestException("Không thể đọc ảnh đại diện.");
        }
    }

    @Override
    public StoredFile storeApplicationCv(MultipartFile file, Long applicationId) {
        if (applicationId == null || applicationId <= 0) {
            throw new BadRequestException("Thiếu mã đơn ứng tuyển hợp lệ.");
        }
        FileValidation.validatePdf(file);
        String original = FileValidation.sanitizeOriginalName(file.getOriginalFilename());
        Path target = safeGeneratedTarget(applicationCvRoot, "application-" + applicationId + ".pdf");
        write(file, target);
        registerDeleteOnRollback(target.toString());
        return new StoredFile(original, target.toString());
    }

    /**
     * Chỉ xoá file nằm trong các root do hệ thống quản lý. Path ngoài storage bị bỏ qua.
     */
    @Override
    public void deleteQuietly(String storedPath) {
        if (storedPath == null || storedPath.isBlank()) return;
        try {
            Path path = resolveStoredPath(storedPath, false, cvRoot, applicationCvRoot, avatarRoot);
            if (path == null || !Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return;
            Files.deleteIfExists(path);
        } catch (RuntimeException | IOException ex) {
            log.warn("Không thể xoá file storage {}", storedPath, ex);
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

    /**
     * Snapshot chỉ được copy từ CV gốc của candidate, tuyệt đối không cho caller
     * dùng method này để copy arbitrary file của server.
     */
    @Override
    public String copyForApplication(String sourcePath, Long applicationId) {
        if (sourcePath == null || sourcePath.isBlank() || applicationId == null || applicationId <= 0) return null;
        Path source = resolveStoredPath(sourcePath, false, cvRoot);
        if (source == null || !Files.exists(source, LinkOption.NOFOLLOW_LINKS)) return null;
        Path target = safeGeneratedTarget(applicationCvRoot, "application-" + applicationId + ".pdf");
        try {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            registerDeleteOnRollback(target.toString());
            return target.toString();
        } catch (IOException ex) {
            log.warn("Không thể snapshot CV cho application #{}", applicationId, ex);
            throw new BadRequestException("Không thể tạo bản snapshot CV cho đơn ứng tuyển.");
        }
    }

    @Override
    public Resource load(String storedPath) {
        Path path = requireExistingPath(storedPath, "File CV không còn tồn tại trên máy chủ.", cvRoot, applicationCvRoot);
        try {
            return new UrlResource(path.toUri());
        } catch (IOException ex) {
            throw new BadRequestException("Không thể đọc file CV.");
        }
    }

    private void validateConfiguredRoots() {
        Path cvParent = cvRoot.getParent();
        if (cvParent != null && cvRoot.equals(cvParent)) {
            throw new IllegalStateException("APP_CV_DIR không hợp lệ.");
        }
        if (avatarRoot.equals(cvRoot) || avatarRoot.startsWith(cvRoot) || cvRoot.startsWith(avatarRoot)
                || avatarRoot.equals(applicationCvRoot) || avatarRoot.startsWith(applicationCvRoot)
                || applicationCvRoot.startsWith(avatarRoot)) {
            throw new IllegalStateException("CV directory, application-CV directory và avatar directory không được chồng lấn.");
        }
    }

    private Path safeGeneratedTarget(Path root, String filename) {
        Path target = root.resolve(filename).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalStateException("Đường dẫn storage không hợp lệ.");
        }
        return target;
    }

    private Path requireExistingPath(String storedPath, String notFoundMessage, Path... allowedRoots) {
        Path path = resolveStoredPath(storedPath, true, allowedRoots);
        if (path == null) throw new BadRequestException(notFoundMessage);
        return path;
    }

    /**
     * Kiểm tra cả normalized path lẫn real path để symlink không thể thoát khỏi root.
     */
    private Path resolveStoredPath(String storedPath, boolean failOnInvalid, Path... allowedRoots) {
        try {
            if (storedPath == null || storedPath.isBlank()) {
                if (failOnInvalid) throw new BadRequestException("Đường dẫn file không hợp lệ.");
                return null;
            }
            Path normalized = Paths.get(storedPath).toAbsolutePath().normalize();
            for (Path root : allowedRoots) {
                if (!normalized.startsWith(root)) continue;
                if (!Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)) {
                    if (failOnInvalid) throw new BadRequestException("File không còn tồn tại trên máy chủ.");
                    return null;
                }
                if (!Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
                    if (failOnInvalid) throw new BadRequestException("Đường dẫn file không hợp lệ.");
                    return null;
                }
                Path realRoot = root.toRealPath();
                Path realFile = normalized.toRealPath();
                if (!realFile.startsWith(realRoot)) {
                    if (failOnInvalid) throw new BadRequestException("Đường dẫn file không hợp lệ.");
                    return null;
                }
                return realFile;
            }
            if (failOnInvalid) throw new BadRequestException("File không thuộc khu vực lưu trữ được phép.");
            return null;
        } catch (java.nio.file.InvalidPathException ex) {
            if (failOnInvalid) throw new BadRequestException("Đường dẫn file không hợp lệ.");
            return null;
        } catch (IOException ex) {
            if (failOnInvalid) throw new BadRequestException("Không thể xác thực đường dẫn file.");
            return null;
        }
    }

    private void write(MultipartFile file, Path target) {
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new BadRequestException("Không thể lưu tệp lên máy chủ.");
        }
    }

}
