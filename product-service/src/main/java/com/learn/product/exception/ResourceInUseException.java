package com.learn.product.exception;

// The resource cannot be removed because other data still points to it
public class ResourceInUseException extends RuntimeException {

    public ResourceInUseException(String message) {
        super(message);
    }
}
