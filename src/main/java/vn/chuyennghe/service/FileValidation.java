package vn.chuyennghe.service;

import org.springframework.web.multipart.MultipartFile;
import vn.chuyennghe.common.exception.BadRequestException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Paths;
import java.util.Iterator;
import java.util.Locale;

/**
 * Kiểm tra tệp tải lên (PDF/ảnh): đuôi file, magic bytes, kích thước, số điểm ảnh.
 * Dùng chung cho mọi nơi lưu trữ (ổ đĩa local hoặc Amazon S3) nên quy tắc nghiệp vụ
 * "CV chỉ PDF ≤ 5 MB, avatar JPG/PNG ≤ 2 MB" không bị lệch giữa các môi trường.
 */
public final class FileValidation {

    private static final long MAX_CV_BYTES = 5 * 1024 * 1024;
    private static final long MAX_AVATAR_BYTES = 2 * 1024 * 1024;
    private static final int MAX_AVATAR_DIMENSION = 5000;
    private static final long MAX_AVATAR_PIXELS = 25_000_000L;

    private FileValidation() {}

    public static void validatePdf(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BadRequestException("Vui lòng chọn file CV PDF.");
        if (file.getSize() > MAX_CV_BYTES) throw new BadRequestException("CV PDF tối đa 5 MB.");
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".pdf")) throw new BadRequestException("Chỉ chấp nhận CV định dạng PDF.");
        try (InputStream in = file.getInputStream()) {
            byte[] header = in.readNBytes(5);
            if (header.length < 5 || header[0] != '%' || header[1] != 'P' || header[2] != 'D' || header[3] != 'F' || header[4] != '-') {
                throw new BadRequestException("File không phải PDF hợp lệ.");
            }
        } catch (IOException ex) {
            throw new BadRequestException("Không thể đọc file CV.");
        }
    }

    public static void validateAvatar(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BadRequestException("Vui lòng chọn ảnh đại diện.");
        if (file.getSize() > MAX_AVATAR_BYTES) throw new BadRequestException("Ảnh đại diện tối đa 2 MB.");
        String original = sanitizeOriginalName(file.getOriginalFilename());
        String lower = original.toLowerCase(Locale.ROOT);
        if (!(lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg"))) {
            throw new BadRequestException("Chỉ chấp nhận ảnh JPG hoặc PNG.");
        }
        try (InputStream in = file.getInputStream()) {
            byte[] header = in.readNBytes(8);
            boolean png = header.length >= 8
                    && (header[0] & 0xFF) == 0x89 && header[1] == 0x50 && header[2] == 0x4E && header[3] == 0x47
                    && header[4] == 0x0D && header[5] == 0x0A && header[6] == 0x1A && header[7] == 0x0A;
            boolean jpeg = header.length >= 3
                    && (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF;
            if ((lower.endsWith(".png") && !png) || ((lower.endsWith(".jpg") || lower.endsWith(".jpeg")) && !jpeg)) {
                throw new BadRequestException("Nội dung ảnh không khớp với phần mở rộng JPG/PNG.");
            }
        } catch (IOException ex) {
            throw new BadRequestException("Không thể đọc ảnh đại diện.");
        }
        validateImageDimensions(file);
    }

    private static void validateImageDimensions(MultipartFile file) {
        try (ImageInputStream input = ImageIO.createImageInputStream(file.getInputStream())) {
            if (input == null) throw new BadRequestException("Không đọc được metadata ảnh.");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new BadRequestException("File ảnh không hợp lệ.");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > MAX_AVATAR_DIMENSION || height > MAX_AVATAR_DIMENSION
                        || (long) width * height > MAX_AVATAR_PIXELS) {
                    throw new BadRequestException("Kích thước ảnh quá lớn. Tối đa 5000x5000 và 25 MP.");
                }
            } finally {
                reader.dispose();
            }
        } catch (BadRequestException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new BadRequestException("File ảnh không hợp lệ hoặc bị hỏng.");
        }
    }


    public static String sanitizeOriginalName(String original) {
        String name;
        try {
            name = original == null ? "CV.pdf" : Paths.get(original).getFileName().toString();
        } catch (java.nio.file.InvalidPathException ex) {
            throw new BadRequestException("Tên file không hợp lệ.");
        }
        name = name.replaceAll("[\\x00-\\x1F\\x7F]", "_").trim();
        if (name.isBlank()) name = "CV.pdf";
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }
}
