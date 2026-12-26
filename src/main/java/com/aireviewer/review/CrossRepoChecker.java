package com.aireviewer.review;

import com.aireviewer.common.util.ApiRef;
import com.aireviewer.common.util.Json;
import com.aireviewer.domain.CodeRepo;
import com.aireviewer.domain.DesignDoc;
import com.aireviewer.domain.repository.CodeRepoRepository;
import com.aireviewer.domain.repository.DesignDocRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Uses the provides/consumes index of the other repos in the workspace:
 * an endpoint this PR removes or changes that another repo consumes is a cross-repo break.
 */
@Component
@RequiredArgsConstructor
public class CrossRepoChecker {

    private final CodeRepoRepository codeRepoRepository;
    private final DesignDocRepository designDocRepository;

    public record Consumer(String repo, String doc, String api) {
    }

    public List<Map<String, Object>> check(CodeRepo repo, List<String> removedEndpoints, List<String> addedConsumes) {
        List<Map<String, Object>> warnings = new ArrayList<>();
        if (removedEndpoints.isEmpty() && addedConsumes.isEmpty()) {
            return warnings;
        }
        List<CodeRepo> siblings = codeRepoRepository.findByWorkspaceIdOrderByFullNameAsc(repo.getWorkspaceId()).stream()
                .filter(r -> !r.getId().equals(repo.getId())).toList();
        Map<Long, CodeRepo> byId = new HashMap<>();
        siblings.forEach(r -> byId.put(r.getId(), r));
        List<DesignDoc> docs = byId.isEmpty() ? List.of() : designDocRepository.findByRepoIdIn(byId.keySet());

        for (String removed : removedEndpoints) {
            for (DesignDoc d : docs) {
                for (Map<String, Object> c : Json.maps(d.getFrontMatter() == null ? null : d.getFrontMatter().get("consumes"))) {
                    String api = Json.str(c.get("api"));
                    String service = Json.str(c.get("service"));
                    if (api != null && ApiRef.same(api, removed) && servesThisRepo(service, repo)) {
                        warnings.add(Json.map("type", "BREAKING", "api", removed, "consumerRepo", byId.get(d.getRepoId()).getFullName(),
                                "consumerDoc", d.getPath(),
                                "message", "This PR removes or changes " + removed + ", which " + byId.get(d.getRepoId()).getFullName()
                                        + " consumes (" + d.getPath() + ")."));
                    }
                }
            }
        }
        Set<String> provided = new HashSet<>();
        for (DesignDoc d : docs) {
            Json.strings(d.getFrontMatter() == null ? null : d.getFrontMatter().get("provides")).forEach(p -> provided.add(ApiRef.key(p)));
        }
        for (String consumed : addedConsumes) {
            int space = consumed.indexOf(' ');
            String api = space < 0 ? consumed : consumed.substring(space + 1);
            String service = space < 0 ? "" : consumed.substring(0, space);
            if ("external".equals(service) || service.contains(".")) {
                continue;
            }
            if (!docs.isEmpty() && !provided.contains(ApiRef.key(api))) {
                warnings.add(Json.map("type", "UNKNOWN_PROVIDER", "api", api, "service", service,
                        "message", "This PR starts calling " + service + " " + api + ", but no repo in the workspace documents providing it."));
            }
        }
        return warnings;
    }

    /** Consumers name the provider loosely (service name); accept a match on the repo's short name or when unspecified. */
    private static boolean servesThisRepo(String service, CodeRepo repo) {
        if (service == null || service.isBlank()) {
            return true;
        }
        String s = service.toLowerCase(Locale.ROOT);
        String name = repo.shortName().toLowerCase(Locale.ROOT);
        return s.contains(name) || name.contains(s);
    }
}
