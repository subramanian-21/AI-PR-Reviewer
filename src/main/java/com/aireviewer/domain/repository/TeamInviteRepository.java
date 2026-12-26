package com.aireviewer.domain.repository;

import com.aireviewer.common.enums.*;
import com.aireviewer.domain.TeamInvite;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@SuppressWarnings("unused")
public interface TeamInviteRepository extends JpaRepository<TeamInvite, Long> {

    List<TeamInvite> findByPlatformIdAndLoginIgnoreCaseAndStatus(Long platformId, String login, InviteStatus status);

    Optional<TeamInvite> findByTokenHash(String tokenHash);

    List<TeamInvite> findByTeamIdOrderByCreatedAtDesc(Long teamId);
}
