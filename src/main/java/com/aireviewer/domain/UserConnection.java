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
@Table(name = "user_connections")
@Getter
@Setter
@SuppressWarnings("unused")
public class UserConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private Long platformId;
    private String externalUserId;
    private String login;
    @JsonIgnore
    @Column(name = "access_token_enc")
    private byte[] accessTokenEnc;
    private ConnectionStatus status = ConnectionStatus.ACTIVE;
    @CreationTimestamp
    private Instant createdAt;
}
