package com.aireviewer.domain.repository;

import com.aireviewer.common.enums.*;
import com.aireviewer.domain.DocDraftFile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@SuppressWarnings("unused")
public interface DocDraftFileRepository extends JpaRepository<DocDraftFile, Long> {

    List<DocDraftFile> findByDraftIdAndRevLessThanEqualOrderByRevAsc(Long draftId, int rev);

    List<DocDraftFile> findByDraftIdAndRev(Long draftId, int rev);

    void deleteByDraftId(Long draftId);
}
