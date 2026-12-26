package com.aireviewer.doc;

import com.aireviewer.common.util.Glob;
import com.aireviewer.common.util.Json;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Gate before a doc set can be committed. Errors block; warnings are shown to the reviewer. */
@Component
public class DocValidator {

    public record ValidationResult(List<String> errors, List<String> warnings) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    public ValidationResult validate(Map<String, String> fullSet, List<String> repoTree) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (!fullSet.containsKey(DocLayout.ARCHITECTURE)) {
            errors.add(DocLayout.ARCHITECTURE + " is required");
        }
        if (!fullSet.containsKey(DocLayout.CODE_STRUCTURE)) {
            errors.add(DocLayout.CODE_STRUCTURE + " is required");
        }
        for (Map.Entry<String, String> e : fullSet.entrySet()) {
            String rel = e.getKey();
            if (!rel.endsWith(".md")) {
                continue;
            }
            FrontMatter.Parsed p = FrontMatter.parse(e.getValue());
            Map<String, Object> meta = p.meta();
            if (meta.isEmpty()) {
                errors.add(rel + ": missing \"ai-review\" front matter");
                continue;
            }
            if (DocIndexer.parseType(meta.get("type"), rel) == null) {
                errors.add(rel + ": unknown type " + meta.get("type"));
            }
            if (Json.str(meta.get("title")) == null) {
                warnings.add(rel + ": no title");
            }
            for (String glob : Json.strings(meta.get("covers"))) {
                if (repoTree != null && Glob.isSpecific(List.of(glob)) && repoTree.stream().noneMatch(path -> Glob.matches(glob, path))) {
                    warnings.add(rel + ": covers \"" + glob + "\" matches no file in the repo");
                }
            }
            for (String related : Json.strings(meta.get("related"))) {
                if (!fullSet.containsKey(related)) {
                    warnings.add(rel + ": related doc \"" + related + "\" does not exist");
                }
            }
        }
        return new ValidationResult(errors, warnings);
    }
}
