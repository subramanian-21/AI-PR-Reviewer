package com.aireviewer.domain.repository;

import com.aireviewer.common.enums.*;
import com.aireviewer.domain.Workspace;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@SuppressWarnings("unused")
public interface WorkspaceRepository extends JpaRepository<Workspace, Long> {

    List<Workspace> findByTeamIdOrderByNameAsc(Long teamId);

    boolean existsByTeamIdAndNameIgnoreCase(Long teamId, String name);
}
