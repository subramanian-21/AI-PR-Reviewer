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
@Table(name = "jobs")
@Getter
@Setter
@SuppressWarnings("unused")
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private JobType type;
    private TargetType targetType;
    private Long targetId;
    private JobStatus status = JobStatus.QUEUED;
    private Integer progress = 0;
    private String message;
    private String error;
    private Long createdBy;
    @CreationTimestamp
    private Instant createdAt;
    private Instant startedAt;
    private Instant finishedAt;
}
