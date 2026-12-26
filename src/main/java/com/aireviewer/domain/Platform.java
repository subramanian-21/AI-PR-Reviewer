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
@Table(name = "platforms")
@Getter
@Setter
@SuppressWarnings("unused")
public class Platform {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private PlatformType type = PlatformType.GITHUB;
    private String name;
    private String webUrl;
    private String apiUrl;
    private String oauthClientId;
    @JsonIgnore
    @Column(name = "oauth_client_secret_enc")
    private byte[] oauthClientSecretEnc;
    private String oauthScopes = "read:user,user:email,repo";
    private boolean loginEnabled = true;
    private boolean enabled = true;
    private Long createdBy;
    @CreationTimestamp
    private Instant createdAt;
    @UpdateTimestamp
    private Instant updatedAt;
}
