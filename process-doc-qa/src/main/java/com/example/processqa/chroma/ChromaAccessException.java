package com.example.processqa.chroma;

/**
 * 调用 Chroma HTTP API 失败（含非 2xx 状态与解析错误）。
 */
public class ChromaAccessException extends RuntimeException {

    private final int statusCode;

    public ChromaAccessException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public ChromaAccessException(int statusCode, String message, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
