package com.example.project_charity.embedding;

/** Voyage couldn't embed a paragraph: no key, the API is down, or it refused (e.g. rate limited). */
public class EmbeddingUnavailableException extends RuntimeException {

    public EmbeddingUnavailableException(String message) {
        super(message);
    }

    public EmbeddingUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
