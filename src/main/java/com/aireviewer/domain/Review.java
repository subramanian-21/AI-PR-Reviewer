package com.aireviewer.domain;

import com.aireviewer.common.enums.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "reviews")
@Getter
@Setter
@SuppressWarnings("unused")
public class Review {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long repoId;
    private Long requestedBy;
    private int prNumber;
    private String prTitle;
    private String baseSha;
    private String headSha;
    private ReviewMode mode;
    private String docSha;
    private String docBranch;
    private Boolean docSynced;
    private RiskLevel riskLevel;
    private ReviewStatus status = ReviewStatus.QUEUED;
    private String summary;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<Map<String, Object>> crossRepoWarnings;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<Map<String, Object>> docsUsed;
    private String model;
    private Integer tokensUsed;
    private Integer durationMs;
    private String error;
    @CreationTimestamp
    private Instant createdAt;
    private Instant finishedAt;
}
