package app.quiz.core.service;

/** Uniform return object of every service call. */
public final class Result<T> {
    public final boolean success;
    /** "OK" or an error code such as NOT_FOUND, INVALID_ARGUMENT, INVALID_DOCX... */
    public final String code;
    public final String message;
    /** Payload on success; some failures (e.g. import with parse errors) may still carry data. */
    public final T data;

    private Result(boolean success, String code, String message, T data) {
        this.success = success;
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> Result<T> ok(T data) {
        return new Result<>(true, "OK", null, data);
    }

    public static <T> Result<T> fail(String code, String message) {
        return new Result<>(false, code, message, null);
    }

    public static <T> Result<T> fail(String code, String message, T data) {
        return new Result<>(false, code, message, data);
    }

    @Override
    public String toString() {
        return success ? "Result.ok(" + data + ")" : "Result.fail(" + code + ": " + message + ")";
    }
}
