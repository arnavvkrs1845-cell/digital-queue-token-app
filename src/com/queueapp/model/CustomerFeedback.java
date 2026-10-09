package com.queueapp.model;

import java.time.LocalDateTime;

/**
 * Encapsulates post-service Customer Satisfaction (CSAT) rating and feedback.
 */
public class CustomerFeedback {
    private final int ratingStars; // 1 to 5
    private final String comments;
    private final LocalDateTime submittedAt;

    public CustomerFeedback(int ratingStars, String comments) {
        if (ratingStars < 1 || ratingStars > 5) {
            throw new IllegalArgumentException("Rating must be between 1 and 5 stars.");
        }
        this.ratingStars = ratingStars;
        this.comments = (comments != null) ? comments.trim() : "";
        this.submittedAt = LocalDateTime.now();
    }

    public int getRatingStars() {
        return ratingStars;
    }

    public String getComments() {
        return comments;
    }

    public LocalDateTime getSubmittedAt() {
        return submittedAt;
    }
}
