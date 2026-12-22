package vn.chuyennghe.common.exception;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BindException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void invalidDtoRedirectsBackWithValidationMessage() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Form(), "form");
        bindingResult.rejectValue("name", "NotBlank", "Tên không được để trống.");
        MethodArgumentNotValidException exception = mock(MethodArgumentNotValidException.class);
        when(exception.getBindingResult()).thenReturn(bindingResult);

        MockHttpServletRequest request = postRequest("/employer/jobs", "http://localhost/employer/jobs/new");
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = handler.handleValidationException(exception, request, redirect,
                new ExtendedModelMap(), new MockHttpServletResponse());

        assertEquals("redirect:/employer/jobs/new", view);
        assertEquals("Tên không được để trống.", redirect.getFlashAttributes().get("error"));
        assertEquals(Map.of("name", "Tên không được để trống."),
                redirect.getFlashAttributes().get("fieldErrors"));
    }

    @Test
    void bindErrorDoesNotExposeRejectedValue() {
        BindException exception = new BindException(new Form(), "form");
        exception.rejectValue("age", "typeMismatch", "Tuổi phải là số.");
        MockHttpServletRequest request = postRequest("/candidate/profile", "http://localhost/candidate/profile");
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = handler.handleBindException(exception, request, redirect,
                new ExtendedModelMap(), new MockHttpServletResponse());

        assertEquals("redirect:/candidate/profile", view);
        assertEquals("Có trường dữ liệu sai định dạng. Vui lòng kiểm tra lại.",
                redirect.getFlashAttributes().get("error"));
        assertEquals(Map.of("age", "Tuổi phải là số."),
                redirect.getFlashAttributes().get("fieldErrors"));
    }

    @Test
    void unreadableDateBodyReturnsSafeBadRequestPage() {
        DateTimeParseException root = new DateTimeParseException("raw parser detail", "bad-date", 0);
        HttpMessageNotReadableException exception = mock(HttpMessageNotReadableException.class);
        when(exception.getCause()).thenReturn(root);
        MockHttpServletRequest request = postRequest("/api/interviews", null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        ExtendedModelMap model = new ExtendedModelMap();

        String view = handler.handleHttpMessageNotReadable(exception, request, model, response);

        assertEquals("error", view);
        assertEquals(400, response.getStatus());
        assertEquals("Thời gian không đúng định dạng. Định dạng hợp lệ: yyyy-MM-dd'T'HH:mm.",
                model.get("message"));
    }

    @Test
    void constraintViolationOnGetReturnsBadRequestPage() {
        @SuppressWarnings("unchecked")
        ConstraintViolation<Object> violation = mock(ConstraintViolation.class);
        Path path = mock(Path.class);
        when(path.toString()).thenReturn("jobId");
        when(violation.getPropertyPath()).thenReturn(path);
        when(violation.getMessage()).thenReturn("Mã việc làm phải lớn hơn 0.");
        ConstraintViolationException exception = new ConstraintViolationException(Set.of(violation));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/jobs/0");
        MockHttpServletResponse response = new MockHttpServletResponse();
        ExtendedModelMap model = new ExtendedModelMap();

        String view = handler.handleConstraintViolation(exception, request,
                new RedirectAttributesModelMap(), model, response);

        assertEquals("error", view);
        assertEquals(400, response.getStatus());
        assertEquals("Mã việc làm phải lớn hơn 0.", model.get("message"));
    }

    private MockHttpServletRequest postRequest(String uri, String referer) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        request.setServerName("localhost");
        request.setServerPort(80);
        if (referer != null) request.addHeader("Referer", referer);
        return request;
    }

    private static class Form {
        private String name;
        private Integer age;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Integer getAge() {
            return age;
        }

        public void setAge(Integer age) {
            this.age = age;
        }
    }
}
