package com.aireviewer.domain;

import com.aireviewer.common.enums.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "repos")
@Getter
@Setter
@SuppressWarnings("unused")
public class CodeRepo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long workspaceId;
    private Long platformId;
    private Long connectionId;
    private Long addedBy;
    private String externalRepoId;
    private String fullName;
    private String defaultBranch;
    private String language;
    private String docBranch;
    private String docPath = "docs/design/";
    private DocApproveAction docApproveAction = DocApproveAction.PR;
    private DocManagedBy docManagedBy = DocManagedBy.BOT;
    private DocStatus docStatus = DocStatus.NO_DOC;
    private String docSyncedSha;
    private String docCommitSha;
    private String headSha;
    @CreationTimestamp
    private Instant createdAt;
    @UpdateTimestamp
    private Instant updatedAt;

    /** Branch that holds the design docs: the configured doc branch, or the default branch. */
    public String effectiveDocBranch() {
        return docBranch == null || docBranch.isBlank() ? defaultBranch : docBranch;
    }

    /** Doc folder, always ending with a slash and without a leading slash. */
    public String docPrefix() {
        String p = docPath == null || docPath.isBlank() ? "docs/design/" : docPath.trim();
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        return p.endsWith("/") ? p : p + "/";
    }

    public String shortName() {
        int i = fullName == null ? -1 : fullName.indexOf(47);
        return i < 0 ? fullName : fullName.substring(i + 1);
    }
}
