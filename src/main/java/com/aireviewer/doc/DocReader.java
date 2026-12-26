package com.aireviewer.doc;

import com.aireviewer.domain.CodeRepo;
import com.aireviewer.scm.ScmClient;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads committed docs straight from the user's repo (the source of truth); nothing is cached. */
@Component
public class DocReader {

    private static final int MAX_DOCS = 150;

    public record DocSet(String branchHeadSha, Map<String, String> files) {
    }

    public DocSet readCommitted(ScmClient client, CodeRepo repo) {
        String head = client.branchHead(repo.getFullName(), repo.effectiveDocBranch());
        Map<String, String> files = new LinkedHashMap<>();
        if (head == null) {
            return new DocSet(null, files);
        }
        String prefix = repo.docPrefix();
        List<String> paths = client.listTree(repo.getFullName(), head).stream()
                .filter(p -> p.startsWith(prefix) && p.endsWith(".md"))
                .limit(MAX_DOCS)
                .toList();
        for (String p : paths) {
            String content = client.fileContent(repo.getFullName(), p, head);
            if (content != null) {
                files.put(p.substring(prefix.length()), content);
            }
        }
        return new DocSet(head, files);
    }

    /** One committed doc (relative path), or null. */
    public String readOne(ScmClient client, CodeRepo repo, String rel) {
        String ref = repo.getDocCommitSha() != null ? repo.getDocCommitSha() : repo.effectiveDocBranch();
        return client.fileContent(repo.getFullName(), repo.docPrefix() + rel, ref);
    }

    public Map<String, String> readMany(ScmClient client, CodeRepo repo, Collection<String> rels) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String rel : rels) {
            String c = readOne(client, repo, rel);
            if (c != null) {
                out.put(rel, c);
            }
        }
        return out;
    }
}
