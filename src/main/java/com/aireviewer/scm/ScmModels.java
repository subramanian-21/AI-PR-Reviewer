package com.aireviewer.scm;

/** Platform-neutral value types returned by {@link ScmClient}. */
public final class ScmModels {

    private ScmModels() {
    }

    public record ScmRepo(String externalId, String fullName, String defaultBranch, String language, boolean canPush, boolean isPrivate) {
    }

    public record ScmPull(int number, String title, String author, String baseRef, String baseSha,
                          String headRef, String headSha, String url, String updatedAt, boolean draft) {
    }

    public record ScmFile(String path, String status, String patch, int additions, int deletions, String previousPath) {
        public boolean removed() {
            return "removed".equals(status);
        }

        public boolean added() {
            return "added".equals(status);
        }
    }

    public record ScmCompare(String mergeBaseSha, java.util.List<ScmFile> files) {
    }

    public record ScmPullRef(int number, String url) {
    }

    public record ScmReviewComment(String path, int line, String body) {
    }
}
