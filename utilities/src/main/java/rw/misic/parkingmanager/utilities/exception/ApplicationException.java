package rw.misic.parkingmanager.utilities.exception;

import lombok.Getter;

@Getter
public class ApplicationException extends RuntimeException {

    /** HTTP status code (we use int here to keep utilities free of spring-web). */
    private final int statusCode;
    private final String code;

    public ApplicationException(int statusCode, String code, String message) {
        super(message);
        this.statusCode = statusCode;
        this.code = code;
    }

    public static ApplicationException badRequest(String code, String message) {
        return new ApplicationException(400, code, message);
    }

    public static ApplicationException conflict(String code, String message) {
        return new ApplicationException(409, code, message);
    }

    public static ApplicationException notFound(String code, String message) {
        return new ApplicationException(404, code, message);
    }

    public static ApplicationException unauthorized(String code, String message) {
        return new ApplicationException(401, code, message);
    }
}
