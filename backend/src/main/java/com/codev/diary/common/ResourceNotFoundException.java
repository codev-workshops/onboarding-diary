package com.codev.diary.common;

/** Maps to 404; also used for records outside the caller's access scope so their existence is not revealed. */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }

    public static ResourceNotFoundException of(String resource, Object id) {
        return new ResourceNotFoundException(resource + " " + id + " was not found.");
    }
}
