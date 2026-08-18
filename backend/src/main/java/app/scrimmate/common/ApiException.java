package app.scrimmate.common;

import org.springframework.http.HttpStatus;

/** Application-level error carrying the HTTP status it should surface as. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    // --- Common cases, as named factories so call sites stay readable ---

    public static ApiException notFound(String what) {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
    }

    public static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message);
    }

    public static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, "CONFLICT", message);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }

    public static ApiException unauthorized(String message) {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message);
    }

    /** Raised when a user must accept a newer waiver version before continuing. */
    public static ApiException waiverRequired(int currentVersion) {
        return new ApiException(HttpStatus.FORBIDDEN, "WAIVER_REQUIRED",
                "You must accept waiver version " + currentVersion + " before continuing");
    }
}
