package com.aireviewer.doc;

import com.aireviewer.common.enums.DocApproveAction;
import com.aireviewer.common.enums.DraftFileAction;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.scm.ScmClient;
import com.aireviewer.scm.ScmClientFactory;
import com.aireviewer.scm.ScmException;
import com.aireviewer.scm.ScmModels.ScmPullRef;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/** Writes an approved draft to the repo: direct commit or a PR into the doc branch. */
@Service
@RequiredArgsConstructor
public class DocPublisher {

    private final ScmClientFactory scmClientFactory;
    private final DocReader docReader;
    private final DocValidator docValidator;

    public record DraftChange(String path, DraftFileAction action, String content) {
    }

    public record PublishResult(String commitRef, String docCommitSha, boolean committed, Map<String, String> fullSet,
                                DocValidator.ValidationResult validation) {
    }

    public Map<String, String> fullSet(ScmClient client, CodeRepo repo, Map<String, DraftChange> changes) {
        Map<String, String> full = new LinkedHashMap<>(docReader.readCommitted(client, repo).files());
        changes.forEach((path, c) -> {
            if (c.action() == DraftFileAction.DELETE) {
                full.remove(path);
            } else {
                full.put(path, c.content());
            }
        });
        return full;
    }

    public DocValidator.ValidationResult validate(Long actorUserId, CodeRepo repo, Map<String, DraftChange> changes) {
        ScmClient client = scmClientFactory.forUserOrRepo(actorUserId, repo);
        String head = client.branchHead(repo.getFullName(), repo.getDefaultBranch());
        return docValidator.validate(fullSet(client, repo, changes), head == null ? null : client.listTree(repo.getFullName(), head));
    }

    public PublishResult publish(CodeRepo repo, Long actorUserId, Long draftId, Map<String, DraftChange> changes) {
        ScmClient client = scmClientFactory.forUserOrRepo(actorUserId, repo);
        String fullName = repo.getFullName();
        Map<String, String> full = fullSet(client, repo, changes);
        String codeHead = client.branchHead(fullName, repo.getDefaultBranch());
        DocValidator.ValidationResult validation = docValidator.validate(full, codeHead == null ? null : client.listTree(fullName, codeHead));
        if (!validation.ok()) {
            throw ApiException.badRequest("Docs are not valid: " + String.join("; ", validation.errors()));
        }
        Map<String, String> writes = new LinkedHashMap<>();
        changes.forEach((path, c) -> writes.put(repo.docPrefix() + path, c.action() == DraftFileAction.DELETE ? null : c.content()));
        String message = "docs(ai-review): update design docs (draft #" + draftId + ")";
        String branch = repo.effectiveDocBranch();
        boolean dedicated = repo.getDocBranch() != null && !repo.getDocBranch().isBlank() && !repo.getDocBranch().equals(repo.getDefaultBranch());
        String docBranchHead = client.branchHead(fullName, branch);

        if (repo.getDocApproveAction() == DocApproveAction.COMMIT || (docBranchHead == null && dedicated)) {
            try {
                String sha = client.commitFiles(fullName, branch, writes, message, dedicated);
                return new PublishResult("commit:" + sha, sha, true, full, validation);
            } catch (ScmException e) {
                if (docBranchHead == null || (e.getStatus() != 403 && e.getStatus() != 409 && e.getStatus() != 422)) {
                    throw e;
                }
                // protected branch: fall back to a pull request
            }
        }
        if (docBranchHead == null) {
            throw ApiException.badRequest("Doc branch " + branch + " does not exist");
        }
        String prBranch = "ai-review/docs-" + draftId + "-" + (System.currentTimeMillis() / 1000);
        client.createBranch(fullName, prBranch, docBranchHead);
        client.commitFiles(fullName, prBranch, writes, message, false);
        ScmPullRef pr = client.createPull(fullName, prBranch, branch, "Design docs update (AI review draft #" + draftId + ")",
                "Design docs reviewed and approved in AI PR Reviewer (draft #" + draftId + ").\n\nMerge this PR, then use \"Refresh docs\" in the dashboard.");
        return new PublishResult("pr:#" + pr.number() + " " + pr.url(), null, false, full, validation);
    }
}
