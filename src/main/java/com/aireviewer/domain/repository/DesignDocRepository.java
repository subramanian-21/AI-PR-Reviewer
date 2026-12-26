package com.aireviewer.domain.repository;

import com.aireviewer.common.enums.*;
import com.aireviewer.domain.DesignDoc;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@SuppressWarnings("unused")
public interface DesignDocRepository extends JpaRepository<DesignDoc, Long> {

    List<DesignDoc> findByRepoIdOrderByPathAsc(Long repoId);

    List<DesignDoc> findByRepoIdIn(Collection<Long> repoIds);

    Optional<DesignDoc> findByRepoIdAndPath(Long repoId, String path);
}
