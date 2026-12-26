package com.aireviewer.doc;

import com.aireviewer.common.enums.DocStatus;
import com.aireviewer.common.enums.DocType;
import com.aireviewer.common.util.Json;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.domain.DesignDoc;
import com.aireviewer.domain.repository.CodeRepoRepository;
import com.aireviewer.domain.repository.DesignDocRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/** Builds the design_docs "index cards" (metadata only) from committed doc files. */
@Service
@RequiredArgsConstructor
public class DocIndexer {

    private final DesignDocRepository designDocRepository;
    private final CodeRepoRepository codeRepoRepository;

    @Transactional
    public void index(Long repoId, Map<String, String> files, String docCommitSha, Long approvedBy) {
        CodeRepo repo = codeRepoRepository.findById(repoId).orElseThrow();
        Map<String, DesignDoc> existing = new HashMap<>();
        designDocRepository.findByRepoIdOrderByPathAsc(repoId).forEach(d -> existing.put(d.getPath(), d));
        Set<String> seen = new HashSet<>();
        boolean hasOverview = false;
        boolean hasStructure = false;
        String overviewSynced = null;
        for (Map.Entry<String, String> e : files.entrySet()) {
            String rel = e.getKey();
            FrontMatter.Parsed parsed = FrontMatter.parse(e.getValue());
            Map<String, Object> meta = parsed.meta();
            DocType type = parseType(meta.get("type"), rel);
            if (type == null) {
                continue;
            }
            DesignDoc d = existing.getOrDefault(rel, new DesignDoc());
            d.setRepoId(repoId);
            d.setPath(rel);
            d.setDocType(type);
            String title = Json.str(meta.get("title"));
            d.setTitle(title == null || title.isBlank() ? rel : title);
            List<String> covers = Json.strings(meta.get("covers"));
            d.setCovers(covers.toArray(new String[0]));
            d.setRelatedPaths(Json.strings(meta.get("related")).toArray(new String[0]));
            d.setFrontMatter(meta);
            d.setSyncedSha(Json.str(meta.get("last_synced_sha")));
            d.setDocCommitSha(docCommitSha);
            if (approvedBy != null) {
                d.setApprovedBy(approvedBy);
                d.setApprovedAt(Instant.now());
            }
            designDocRepository.save(d);
            seen.add(rel);
            if (type == DocType.OVERVIEW) {
                hasOverview = true;
                overviewSynced = d.getSyncedSha();
            } else if (type == DocType.CODE_STRUCTURE) {
                hasStructure = true;
            }
        }
        existing.values().stream().filter(d -> !seen.contains(d.getPath())).forEach(designDocRepository::delete);

        repo.setDocCommitSha(docCommitSha);
        if (hasOverview && hasStructure) {
            repo.setDocSyncedSha(overviewSynced);
            if (repo.getDocStatus() != DocStatus.GENERATING_DOC && repo.getDocStatus() != DocStatus.AWAITING_DOC_REVIEW) {
                repo.setDocStatus(statusFor(repo));
            }
        } else if (repo.getDocStatus() == DocStatus.READY || repo.getDocStatus() == DocStatus.DOC_OUTDATED) {
            repo.setDocStatus(DocStatus.NO_DOC);
        }
    }

    @Transactional(readOnly = true)
    public boolean hasBaseDocs(Long repoId) {
        List<DesignDoc> docs = designDocRepository.findByRepoIdOrderByPathAsc(repoId);
        return docs.stream().anyMatch(d -> d.getDocType() == DocType.OVERVIEW)
                && docs.stream().anyMatch(d -> d.getDocType() == DocType.CODE_STRUCTURE);
    }

    public static DocStatus statusFor(CodeRepo repo) {
        if (repo.getDocSyncedSha() == null || repo.getHeadSha() == null || repo.getDocSyncedSha().equals(repo.getHeadSha())) {
            return DocStatus.READY;
        }
        return DocStatus.DOC_OUTDATED;
    }

    static DocType parseType(Object type, String rel) {
        if (type != null) {
            try {
                return DocType.valueOf(String.valueOf(type).trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // fall back to the path
            }
        }
        return DocLayout.typeForPath(rel);
    }
}
