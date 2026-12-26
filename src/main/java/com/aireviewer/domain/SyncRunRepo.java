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
@Table(name = "sync_run_repos")
@Getter
@Setter
@SuppressWarnings("unused")
public class SyncRunRepo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long syncRunId;
    private Long repoId;
    private String fromSha;
    private String toSha;
    private SyncRepoResult result = SyncRepoResult.PENDING;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> archChanges;
    private String error;
}
