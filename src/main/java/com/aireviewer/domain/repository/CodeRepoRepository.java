package com.aireviewer.domain.repository;

import com.aireviewer.common.enums.*;
import com.aireviewer.domain.CodeRepo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@SuppressWarnings("unused")
public interface CodeRepoRepository extends JpaRepository<CodeRepo, Long> {

    List<CodeRepo> findByWorkspaceIdOrderByFullNameAsc(Long workspaceId);

    List<CodeRepo> findByWorkspaceIdIn(Collection<Long> workspaceIds);

    boolean existsByWorkspaceIdAndPlatformIdAndExternalRepoId(Long workspaceId, Long platformId, String externalRepoId);
}
