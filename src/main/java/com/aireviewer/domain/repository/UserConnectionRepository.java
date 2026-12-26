package com.aireviewer.domain.repository;

import com.aireviewer.common.enums.*;
import com.aireviewer.domain.UserConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@SuppressWarnings("unused")
public interface UserConnectionRepository extends JpaRepository<UserConnection, Long> {

    Optional<UserConnection> findByPlatformIdAndExternalUserId(Long platformId, String externalUserId);

    Optional<UserConnection> findByUserIdAndPlatformId(Long userId, Long platformId);

    List<UserConnection> findByUserId(Long userId);
}
