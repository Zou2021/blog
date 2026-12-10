package com.zou.blog.service;

/**
 * A user-correctable validation or uniqueness failure while saving a tag.
 */
public class TagValidationException extends RuntimeException {

    public TagValidationException(String message) {
        super(message);
    }

    public TagValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
