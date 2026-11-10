package com.reviewbot.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "findings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Finding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "review_id", nullable = false)
    private Review review;

    @Column(name = "file_path", nullable = false, length = 512)
    private String filePath;

    @Column(name = "line_number", nullable = false)
    private Integer lineNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 32)
    private FindingSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 64)
    private FindingCategory category;

    @Column(name = "confidence", nullable = false)
    @Builder.Default
    private Float confidence = 1.0f;

    @Column(name = "message", nullable = false, columnDefinition = "text")
    private String message;

    @Column(name = "suggestion", columnDefinition = "text")
    private String suggestion;

    @Column(name = "github_comment_id")
    private Long githubCommentId;

    @Column(name = "posted", nullable = false)
    @Builder.Default
    private boolean posted = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "feedback", nullable = false, length = 32)
    @Builder.Default
    private FeedbackType feedback = FeedbackType.NONE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
    }
}

