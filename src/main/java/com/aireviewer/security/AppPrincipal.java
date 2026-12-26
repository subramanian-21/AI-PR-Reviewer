package com.aireviewer.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** The signed-in user. userId is our own users.id, not the platform's id. */
public class AppPrincipal implements OAuth2User, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Long userId;
    private final Long platformId;
    private final String login;
    private final boolean systemAdmin;
    private final Map<String, Object> attributes;

    public AppPrincipal(Long userId, Long platformId, String login, boolean systemAdmin) {
        this.userId = userId;
        this.platformId = platformId;
        this.login = login;
        this.systemAdmin = systemAdmin;
        this.attributes = Map.of("login", login == null ? "" : login, "userId", userId);
    }

    public Long getUserId() {
        return userId;
    }

    public Long getPlatformId() {
        return platformId;
    }

    public String getLogin() {
        return login;
    }

    public boolean isSystemAdmin() {
        return systemAdmin;
    }

    @Override
    public Map<String, Object> getAttributes() {
        return attributes;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> list = new ArrayList<>();
        list.add(new SimpleGrantedAuthority("ROLE_USER"));
        if (systemAdmin) {
            list.add(new SimpleGrantedAuthority("ROLE_SYSTEM_ADMIN"));
        }
        return list;
    }

    @Override
    public String getName() {
        return String.valueOf(userId);
    }
}
