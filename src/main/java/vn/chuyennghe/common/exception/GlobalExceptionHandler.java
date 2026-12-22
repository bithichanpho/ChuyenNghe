package vn.chuyennghe.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@ControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @Autowired
    private Environment environment;

    /**
     * Lỗi nghiệp vụ người dùng có thể tự sửa. POST: quay lại trang trước kèm thông báo (PRG).
     * GET không có trang trước hợp lệ (vd. vừa đăng nhập xong, Referer là /login): đưa về trang phù hợp với vai trò
     * thay vì đẩy về /login; nếu đích trùng chính URL đang lỗi thì hiển thị trang lỗi để tránh vòng lặp redirect.
     */
    @ExceptionHandler(BadRequestException.class)
    public String handleBadRequest(BadRequestException ex, HttpServletRequest request,
                                   RedirectAttributes ra, Model model, HttpServletResponse response) {
        String message = ex.getMessage() == null ? "Dữ liệu gửi lên chưa hợp lệ." : ex.getMessage();
        if ("GET".equalsIgnoreCase(request.getMethod())) {
            return render(model, response, 400, "Yêu cầu chưa hợp lệ", message);
        }
        String back = previousPage(request);
        if (back == null) back = fallbackFor(request);
        String current = request.getRequestURI();
        if (back.equals(current) || back.startsWith(current + "?")) {
            return render(model, response, 400, "Yêu cầu chưa hợp lệ", message);
        }
        ra.addFlashAttribute("error", message);
        return "redirect:" + back;
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public String handleResourceNotFound(ResourceNotFoundException ex, Model model, HttpServletResponse response) {
        return render(model, response, 404, "Không tìm thấy dữ liệu", ex.getMessage());
    }

    /**
     * Chỉ bắt lỗi ép kiểu/định dạng ngày ở URL hoặc tham số. IllegalArgumentException chung KHÔNG còn bị
     * coi là "sai định dạng" nữa: nó rơi xuống handler cuối (500 + log stack trace) để lỗi lập trình không bị che.
     */
    @ExceptionHandler({DateTimeParseException.class, MethodArgumentTypeMismatchException.class})
    public String handleFormatError(Exception ex, HttpServletRequest request, RedirectAttributes ra,
                                         Model model, HttpServletResponse response) {
        MethodArgumentTypeMismatchException mismatch = ex instanceof MethodArgumentTypeMismatchException value
                ? value : null;
        Throwable root = getRootCause(ex);
        log.error("FORMAT ERROR: method={}, uri={}, exceptionClass={}, message={}",
                request.getMethod(), request.getRequestURI(), ex.getClass().getName(), ex.getMessage(), ex);
        if (mismatch != null) {
            log.error("TYPE MISMATCH: name={}, value={}, requiredType={}",
                    mismatch.getName(), safeLogValue(mismatch.getName(), mismatch.getValue()),
                    mismatch.getRequiredType());
        }
        log.error("ROOT CAUSE: class={}, message={}", root.getClass().getName(), root.getMessage());
        log.warn("Format error: method={}, uri={}, type={}, field={}, requiredType={}, value={}, rootType={}, rootMessage={}",
                request.getMethod(), request.getRequestURI(), ex.getClass().getSimpleName(),
                mismatch == null ? null : mismatch.getName(),
                mismatch == null || mismatch.getRequiredType() == null ? null : mismatch.getRequiredType().getName(),
                mismatch == null ? null : safeLogValue(mismatch.getName(), mismatch.getValue()),
                root.getClass().getSimpleName(), root.getMessage());

        String back = previousPage(request);
        if (back == null || back.equals(request.getRequestURI())) {
            return render(model, response, 400, "Yêu cầu chưa hợp lệ",
                    "Dữ liệu gửi lên chưa đúng định dạng. Vui lòng kiểm tra lại.");
        }
        if (mismatch != null && mismatch.getName() != null && !mismatch.getName().isBlank()) {
            ra.addFlashAttribute("fieldErrors", java.util.Map.of(
                    mismatch.getName(), formatErrorMessage(mismatch.getName())));
        }
        ra.addFlashAttribute("error", "Dữ liệu gửi lên chưa đúng định dạng. Vui lòng kiểm tra trường vừa nhập.");
        return "redirect:" + back;
    }

    /** DTO dùng @Valid không hợp lệ nhưng controller không tự nhận BindingResult. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public String handleValidationException(MethodArgumentNotValidException ex, HttpServletRequest request,
                                            RedirectAttributes ra, Model model, HttpServletResponse response) {
        logValidationErrors("Validation", request, ex.getBindingResult());
        String message = validationMessage(ex.getBindingResult(), "Dữ liệu gửi lên chưa hợp lệ.");
        return handleInvalidInput(request, ra, model, response, message, toFieldErrors(ex.getBindingResult()));
    }

    /** Form dùng @ModelAttribute có giá trị không ép được sang kiểu đích. */
    @ExceptionHandler(BindException.class)
    public String handleBindException(BindException ex, HttpServletRequest request,
                                      RedirectAttributes ra, Model model, HttpServletResponse response) {
        logValidationErrors("Binding", request, ex.getBindingResult());
        return handleInvalidInput(request, ra, model, response,
                "Có trường dữ liệu sai định dạng. Vui lòng kiểm tra lại.",
                toFieldErrors(ex.getBindingResult()));
    }

    /** JSON/request body hỏng, sai kiểu số, enum hoặc ngày giờ. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public String handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpServletRequest request,
                                               Model model, HttpServletResponse response) {
        Throwable root = getRootCause(ex);
        log.warn("Không đọc được request body tại {}. Loại lỗi: {}, nguyên nhân: {}",
                request.getRequestURI(), root.getClass().getSimpleName(), root.getMessage());
        String message = root instanceof DateTimeParseException
                ? "Thời gian không đúng định dạng. Định dạng hợp lệ: yyyy-MM-dd'T'HH:mm."
                : "Dữ liệu gửi lên không đúng định dạng. Vui lòng kiểm tra lại.";
        return render(model, response, 400, "Yêu cầu chưa hợp lệ", message);
    }

    /** Validation trực tiếp trên @RequestParam, @PathVariable hoặc tham số method. */
    @ExceptionHandler(ConstraintViolationException.class)
    public String handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request,
                                            RedirectAttributes ra, Model model, HttpServletResponse response) {
        List<String> errors = ex.getConstraintViolations().stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .toList();
        log.warn("Constraint violation tại {}: {}", request.getRequestURI(), errors);
        String message = ex.getConstraintViolations().stream()
                .map(violation -> violation.getMessage())
                .filter(value -> value != null && !value.isBlank())
                .distinct()
                .limit(3)
                .reduce((left, right) -> left + " " + right)
                .orElse("Dữ liệu gửi lên chưa hợp lệ.");
        return handleInvalidInput(request, ra, model, response, message);
    }

    /** Để Spring Security xử lý 401/403 thay vì biến thành lỗi 500. */
    @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
    public void rethrowSecurity(Exception ex) throws Exception {
        throw ex;
    }

    /** 405, 415, thiếu tham số... giữ đúng mã HTTP gốc thay vì 500. */
    @ExceptionHandler({HttpRequestMethodNotSupportedException.class, HttpMediaTypeNotSupportedException.class,
            ServletRequestBindingException.class})
    public String handleFrameworkClientError(Exception ex, Model model, HttpServletResponse response) {
        int status = ex instanceof ErrorResponse er ? er.getStatusCode().value() : 400;
        String title = status == 405 ? "Phương thức không được hỗ trợ" : "Yêu cầu chưa hợp lệ";
        return render(model, response, status, title, "Yêu cầu không đúng định dạng hoặc thiếu thông tin cần thiết.");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String handleMaxUpload(MaxUploadSizeExceededException ex, HttpServletRequest request, RedirectAttributes ra) {
        String uri = request.getRequestURI();
        String message = "Tệp vượt quá dung lượng cho phép. CV tối đa 5 MB, ảnh đại diện tối đa 2 MB.";
        if (uri != null && uri.equals("/profile/avatar")) {
            ra.addFlashAttribute("avatarError", "Ảnh đại diện vượt quá dung lượng 2 MB.");
            return "redirect:/profile";
        }
        if (uri != null && uri.equals("/candidate/profile/cv")) {
            ra.addFlashAttribute("cvError", "CV PDF vượt quá dung lượng 5 MB.");
            return "redirect:/candidate/profile";
        }
        if (uri != null) {
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("^/candidate/apply/(\\d+)/cv$").matcher(uri);
            if (matcher.matches()) {
                ra.addFlashAttribute("cvError", "CV PDF vượt quá dung lượng 5 MB.");
                return "redirect:/candidate/apply/" + matcher.group(1);
            }
        }
        ra.addFlashAttribute("error", message);
        return "redirect:/";
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public String handleDataConflict(DataIntegrityViolationException ex, HttpServletRequest request,
                                      Model model, HttpServletResponse response) {
        Throwable rootCause = ex.getMostSpecificCause();
        String rootMessage = rootCause != null && rootCause.getMessage() != null ? rootCause.getMessage() : ex.getMessage();
        // Ghi cả stack trace để biết ràng buộc/cột nào bị vi phạm.
        log.error("Xung đột dữ liệu tại {}: {}", request.getRequestURI(), rootMessage, ex);
        String message = "Thao tác bị trùng hoặc xung đột dữ liệu. Hãy tải lại trang và thử lại.";
        // Chỉ hiện chi tiết kỹ thuật ở môi trường dev/test; production không lộ thông tin database cho người dùng.
        if (environment != null && !environment.acceptsProfiles(Profiles.of("production", "supabase"))) {
            message += " [Chi tiết kỹ thuật: " + rootMessage + "]";
        }
        return render(model, response, 409, "Dữ liệu đã tồn tại", message);
    }

    @ExceptionHandler(ConflictException.class)
    public String handleConflict(ConflictException ex, Model model, HttpServletResponse response) {
        return render(model, response, 409, "Dữ liệu vừa thay đổi",
                ex.getMessage() == null ? "Dữ liệu này vừa được thay đổi ở phiên khác. Hãy tải lại trang." : ex.getMessage());
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public String handleOptimisticLock(ObjectOptimisticLockingFailureException ex, Model model,
                                       HttpServletResponse response) {
        return render(model, response, 409, "Dữ liệu vừa thay đổi",
                "Dữ liệu này vừa được người khác cập nhật. Hãy tải lại trang trước khi thao tác tiếp.");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public String handleNotFound(NoResourceFoundException ex, Model model, HttpServletResponse response) {
        return render(model, response, 404, "Không tìm thấy trang",
                "Đường dẫn bạn truy cập không tồn tại hoặc đã bị di chuyển.");
    }

    @ExceptionHandler(Exception.class)
    public String handleUnexpected(Exception ex, HttpServletRequest request, Model model, HttpServletResponse response) {
        log.error("Lỗi không mong đợi tại {}: {}", request.getRequestURI(), ex.getMessage(), ex);
        return render(model, response, 500, "Có lỗi xảy ra",
                "Hệ thống gặp sự cố khi xử lý yêu cầu. Vui lòng thử lại sau ít phút.");
    }

    /** Trang trước (cùng origin) hoặc null nếu không có/không hợp lệ/là trang đăng nhập. Chặn open redirect. */
    private String previousPage(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (referer == null || referer.isBlank()) return null;
        try {
            URI uri = new URI(referer);
            if (!uri.isAbsolute() || uri.getHost() == null) return null;
            if (!uri.getHost().equalsIgnoreCase(request.getServerName())) return null;
            int refPort = uri.getPort();
            int requestPort = request.getServerPort();
            if (refPort == -1) {
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                refPort = "https".equals(scheme) ? 443 : 80;
            }
            if (requestPort == -1) requestPort = "http".equalsIgnoreCase(request.getScheme()) ? 80 : 443;
            if (refPort != requestPort) return null;
            String path = uri.getRawPath();
            if (path == null || path.isBlank() || !path.startsWith("/")) return null;
            if (path.startsWith("/login") || path.startsWith("/register") || path.startsWith("/logout")) return null;
            return path + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
        } catch (URISyntaxException ex) {
            return null;
        }
    }

    /** Trang an toàn theo khu vực khi không có trang trước. */
    private String fallbackFor(HttpServletRequest request) {
        String uri = request.getRequestURI() == null ? "" : request.getRequestURI();
        if (uri.startsWith("/employer")) return "/employer/company";
        if (uri.startsWith("/candidate")) return "/candidate/dashboard";
        if (uri.startsWith("/admin")) return "/admin";
        return "/";
    }

    private String handleInvalidInput(HttpServletRequest request, RedirectAttributes ra, Model model,
                                      HttpServletResponse response, String message) {
        return handleInvalidInput(request, ra, model, response, message, Map.of());
    }

    private String handleInvalidInput(HttpServletRequest request, RedirectAttributes ra, Model model,
                                      HttpServletResponse response, String message,
                                      Map<String, String> fieldErrors) {
        if ("GET".equalsIgnoreCase(request.getMethod())) {
            return render(model, response, 400, "Yêu cầu chưa hợp lệ", message);
        }
        String back = previousPage(request);
        if (back == null) back = fallbackFor(request);
        if (fieldErrors != null && !fieldErrors.isEmpty()) {
            ra.addFlashAttribute("fieldErrors", fieldErrors);
        }
        ra.addFlashAttribute("error", message);
        return "redirect:" + back;
    }

    private Map<String, String> toFieldErrors(BindingResult bindingResult) {
        Map<String, String> errors = new LinkedHashMap<>();
        bindingResult.getFieldErrors().forEach(error -> {
            String message = error.getDefaultMessage();
            errors.putIfAbsent(error.getField(), message == null || message.isBlank()
                    ? "Giá trị không hợp lệ. Vui lòng nhập lại."
                    : message);
        });
        return errors;
    }

    private String formatErrorMessage(String field) {
        return switch (field) {
            case "scheduledAt" -> "Ngày/giờ không đúng định dạng. Vui lòng chọn lại thời gian phỏng vấn.";
            case "durationMinutes" -> "Thời lượng phỏng vấn không đúng định dạng.";
            case "interviewerUserId" -> "Người phỏng vấn không hợp lệ. Vui lòng chọn lại.";
            default -> "Giá trị không đúng định dạng. Vui lòng nhập lại.";
        };
    }

    private Object safeLogValue(String field, Object value) {
        if (value == null) return null;
        String normalizedField = field == null ? "" : field.toLowerCase(Locale.ROOT);
        if (normalizedField.contains("password") || normalizedField.contains("token")
                || normalizedField.contains("secret")) {
            return "[REDACTED]";
        }
        String text = String.valueOf(value);
        return text.length() <= 200 ? text : text.substring(0, 200) + "…";
    }

    private String validationMessage(BindingResult bindingResult, String fallback) {
        String details = bindingResult.getAllErrors().stream()
                .map(error -> error.getDefaultMessage())
                .filter(value -> value != null && !value.isBlank())
                .distinct()
                .limit(3)
                .reduce((left, right) -> left + " " + right)
                .orElse("");
        return details.isBlank() ? fallback : details;
    }

    private void logValidationErrors(String type, HttpServletRequest request, BindingResult bindingResult) {
        List<String> errors = bindingResult.getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .toList();
        log.warn("{} error tại {}: {}", type, request.getRequestURI(), errors);
    }

    private Throwable getRootCause(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }

    private String render(Model model, HttpServletResponse response, int status, String error, String message) {
        response.setStatus(status);
        model.addAttribute("status", status);
        model.addAttribute("error", error);
        model.addAttribute("message", message);
        return "error";
    }
}