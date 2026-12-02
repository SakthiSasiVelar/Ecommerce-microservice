package com.learn.product.config;

// Header names used by the auditing config, the error handler and the controllers.
// The api-gateway will set them later, so they live in one place
public final class RequestHeaders {

    public static final String USER_ID = "X-User-Id";
    public static final String CORRELATION_ID = "X-Correlation-Id";

    private RequestHeaders() {
    }
}
