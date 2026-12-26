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
@Table(name = "findings")
@Getter
@Setter
@SuppressWarnings("unused")
public class Finding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long reviewId;
    private String filePath;
    private int startLine;
    private Integer endLine;
    private Severity severity;
    private FindingCategory category;
    private String message;
    private String suggestion;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<Map<String, Object>> evidence;
    private Double confidence;
    private boolean inDiff;
    private boolean posted;
    private String postedCommentId;
    private Feedback feedback;
    private Long feedbackBy;
}
