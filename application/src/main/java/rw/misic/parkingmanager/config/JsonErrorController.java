package rw.misic.parkingmanager.config;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import rw.misic.parkingmanager.utilities.api.ApiResponse;

import java.util.List;

/**
 * Overrides Spring Boot's default {@code /error} dispatcher so every uncaught servlet-layer
 * failure (including the ones that Tomcat would otherwise answer with its stock HTML 400 page)
 * comes back as our standard JSON envelope. Keeps clients on a single error shape across the
 * API and the MVC-layer edge cases that {@link GlobalExceptionHandler}'s @ControllerAdvice
 * can't reach.
 */
@RestController
public class JsonErrorController implements ErrorController {

    @RequestMapping("/error")
    public ResponseEntity<ApiResponse<Void>> handle(HttpServletRequest request) {
        int status = statusOrDefault(request);
        String message = messageOrDefault(request, status);
        String code = codeFor(status);
        return ResponseEntity.status(status)
                .body(ApiResponse.error(message, List.of(code)));
    }

    private static int statusOrDefault(HttpServletRequest request) {
        Object raw = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        if (raw instanceof Integer i) return i;
        return HttpStatus.INTERNAL_SERVER_ERROR.value();
    }

    private static String messageOrDefault(HttpServletRequest request, int status) {
        Object raw = request.getAttribute(RequestDispatcher.ERROR_MESSAGE);
        if (raw instanceof String s && !s.isBlank()) return s;
        HttpStatus phrase = HttpStatus.resolve(status);
        return phrase == null ? "request failed" : phrase.getReasonPhrase();
    }

    private static String codeFor(int status) {
        return switch (status) {
            case 400 -> "BAD_REQUEST";
            case 401 -> "UNAUTHORIZED";
            case 403 -> "FORBIDDEN";
            case 404 -> "NOT_FOUND";
            case 405 -> "METHOD_NOT_ALLOWED";
            case 413 -> "FILE_TOO_LARGE";
            case 415 -> "UNSUPPORTED_MEDIA_TYPE";
            case 429 -> "TOO_MANY_REQUESTS";
            default -> status >= 500 ? "INTERNAL_ERROR" : "REQUEST_FAILED";
        };
    }
}
