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
@Table(name = "doc_draft_comments")
@Getter
@Setter
@SuppressWarnings("unused")
public class DocDraftComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long draftId;
    private int rev;
    private String docPath;
    private String anchor;
    private Long authorId;
    private String content;
    private boolean resolved;
    @CreationTimestamp
    private Instant createdAt;
}
