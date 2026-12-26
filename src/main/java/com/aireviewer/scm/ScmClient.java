package com.aireviewer.scm;

import com.aireviewer.scm.ScmModels.*;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Everything the app needs from a code host. One instance = one user's token on one platform. */
public interface ScmClient {

    List<ScmRepo> listRepos();

    /** null when the repo does not exist or the token cannot see it. */
    ScmRepo getRepo(String fullName);

    /** Latest commit sha of a branch, or null when the branch does not exist. */
    String branchHead(String fullName, String branch);

    List<ScmPull> listOpenPulls(String fullName);

    ScmPull getPull(String fullName, int number);

    List<ScmFile> pullFiles(String fullName, int number);

    ScmCompare compare(String fullName, String base, String head);

    /** Raw file content at a ref, or null when missing. */
    String fileContent(String fullName, String path, String ref);

    /** All blob paths at a commit sha. */
    List<String> listTree(String fullName, String sha);

    /** Downloads the repo archive at a sha and keeps matching text files in memory (nothing is written to disk). */
    Map<String, String> downloadSources(String fullName, String sha, Predicate<String> include, int maxFiles, long maxChars);

    List<String> searchCode(String fullName, String query);

    /** Commits files (value null = delete) on a branch; creates an orphan branch when missing and allowed. Returns the commit sha. */
    String commitFiles(String fullName, String branch, Map<String, String> files, String message, boolean createOrphanIfMissing);

    void createBranch(String fullName, String branch, String fromSha);

    ScmPullRef createPull(String fullName, String head, String base, String title, String body);

    /** Posts a COMMENT review with inline comments. Returns the review id. */
    String postReview(String fullName, int number, String commitSha, String body, List<ScmReviewComment> comments);

    String postIssueComment(String fullName, int number, String body);
}
