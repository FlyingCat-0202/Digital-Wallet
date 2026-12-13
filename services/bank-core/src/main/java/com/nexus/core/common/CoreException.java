package com.nexus.core.common;

public class CoreException extends RuntimeException {

    private final ErrorCode errorCode;
    private final int httpStatus;

    public CoreException(ErrorCode errorCode, int httpStatus, String message) {
        super(message);
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public static CoreException notFound(ErrorCode code, String message) {
        return new CoreException(code, 404, message);
    }

    public static CoreException conflict(ErrorCode code, String message) {
        return new CoreException(code, 409, message);
    }

    public static CoreException unprocessable(ErrorCode code, String message) {
        return new CoreException(code, 422, message);
    }

    public static CoreException internal(ErrorCode code, String message) {
        return new CoreException(code, 500, message);
    }
}
