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
@Table(name = "team_invites")
@Getter
@Setter
@SuppressWarnings("unused")
public class TeamInvite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long teamId;
    private Long platformId;
    private String login;
    private TeamRole role = TeamRole.MEMBER;
    @JsonIgnore
    private String tokenHash;
    private Long invitedBy;
    private InviteStatus status = InviteStatus.PENDING;
    private Instant expiresAt;
    @CreationTimestamp
    private Instant createdAt;
}
