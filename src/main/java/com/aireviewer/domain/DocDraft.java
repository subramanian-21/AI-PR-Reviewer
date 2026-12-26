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
@Table(name = "doc_drafts")
@Getter
@Setter
@SuppressWarnings("unused")
public class DocDraft {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long repoId;
    private Long createdBy;
    private DraftSource source;
    private DraftStatus status = DraftStatus.OPEN;
    private int currentRev;
    private String baseDocCommitSha;
    private Instant submittedAt;
    private Long reviewedBy;
    private Instant reviewedAt;
    private String reviewNote;
    private String commitRef;
    @CreationTimestamp
    private Instant createdAt;
    @UpdateTimestamp
    private Instant updatedAt;
}
