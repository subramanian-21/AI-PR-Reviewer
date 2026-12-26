package com.aireviewer.review;

import com.aireviewer.common.enums.RiskLevel;
import com.aireviewer.scm.ScmModels.ScmFile;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Cheap, explainable risk score for a PR and its files (no AI). */
public final class RiskScorer {

    private static final Pattern SENSITIVE = Pattern.compile(
            "(auth|security|login|password|token|crypto|payment|billing|migration|schema|permission|acl|session|secret)");

    private RiskScorer() {
    }

    public static int fileScore(ScmFile f) {
        int score = Math.min(50, f.additions() + f.deletions());
        if (SENSITIVE.matcher(f.path().toLowerCase(Locale.ROOT)).find()) {
            score += 40;
        }
        if (f.path().endsWith(".sql") || f.path().contains("/db/")) {
            score += 20;
        }
        if (f.path().contains("/test/")) {
            score -= 20;
        }
        return score;
    }

    public static RiskLevel level(List<ScmFile> files) {
        int lines = files.stream().mapToInt(f -> f.additions() + f.deletions()).sum();
        boolean sensitive = files.stream().anyMatch(f -> SENSITIVE.matcher(f.path().toLowerCase(Locale.ROOT)).find());
        if (sensitive || lines > 800 || files.size() > 40) {
            return RiskLevel.HIGH;
        }
        if (lines > 200 || files.size() > 10) {
            return RiskLevel.MEDIUM;
        }
        return RiskLevel.LOW;
    }
}
