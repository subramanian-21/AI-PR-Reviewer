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
@Table(name = "doc_gaps")
@Getter
@Setter
@SuppressWarnings("unused")
public class DocGap {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long repoId;
    private Long draftId;
    private String docPath;
    private GapType type = GapType.DOUBT;
    private String question;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> context;
    private String answer;
    private GapStatus status = GapStatus.OPEN;
    private Long answeredBy;
    @CreationTimestamp
    private Instant createdAt;
    private Instant answeredAt;
}
