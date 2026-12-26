package com.aireviewer.domain.repository;

import com.aireviewer.common.enums.*;
import com.aireviewer.domain.DocDraft;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@SuppressWarnings("unused")
public interface DocDraftRepository extends JpaRepository<DocDraft, Long> {

    Optional<DocDraft> findFirstByRepoIdAndStatusIn(Long repoId, Collection<DraftStatus> statuses);

    List<DocDraft> findByRepoIdInAndStatusInOrderByUpdatedAtDesc(Collection<Long> repoIds, Collection<DraftStatus> statuses);

    List<DocDraft> findTop10ByRepoIdOrderByCreatedAtDesc(Long repoId);
}
