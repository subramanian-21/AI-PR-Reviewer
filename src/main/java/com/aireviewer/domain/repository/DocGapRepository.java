package com.aireviewer.domain.repository;

import com.aireviewer.common.enums.*;
import com.aireviewer.domain.DocGap;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@SuppressWarnings("unused")
public interface DocGapRepository extends JpaRepository<DocGap, Long> {

    List<DocGap> findByRepoIdOrderByCreatedAtDesc(Long repoId);

    List<DocGap> findByDraftIdOrderByCreatedAtAsc(Long draftId);
}
