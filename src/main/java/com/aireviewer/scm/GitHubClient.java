package com.aireviewer.scm;

import com.aireviewer.scm.ScmModels.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** GitHub (and GitHub Enterprise via apiUrl) REST client. */
public class GitHubClient implements ScmClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(90);
    private static final String JSON = "application/vnd.github+json";
    private static final String RAW = "application/vnd.github.raw+json";
    private static final int MAX_FILE_BYTES = 300_000;

    private final String apiUrl;
    private final String token;
    private final ObjectMapper mapper;
    private final HttpClient http;

    public GitHubClient(String apiUrl, String token, ObjectMapper mapper) {
        this.apiUrl = apiUrl.endsWith("/") ? apiUrl.substring(0, apiUrl.length() - 1) : apiUrl;
        this.token = token;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20))
                .build();
    }

    // ------------------------------------------------------------------ repos / branches

    @Override
    public List<ScmRepo> listRepos() {
        List<ScmRepo> out = new ArrayList<>();
        for (int page = 1; page <= 5; page++) {
            JsonNode arr = get("/user/repos?per_page=100&sort=updated&affiliation=owner,collaborator,organization_member&page=" + page);
            for (JsonNode n : arr) {
                out.add(toRepo(n));
            }
            if (arr.size() < 100) {
                break;
            }
        }
        return out;
    }

    @Override
    public ScmRepo getRepo(String fullName) {
        try {
            JsonNode n = getOrNull("/repos/" + fullName);
            return n == null ? null : toRepo(n);
        } catch (ScmException e) {
            if (e.getStatus() == 403) {
                return null;
            }
            throw e;
        }
    }

    @Override
    public String branchHead(String fullName, String branch) {
        JsonNode n = getOrNull("/repos/" + fullName + "/branches/" + encodePath(branch));
        return n == null ? null : n.path("commit").path("sha").asText(null);
    }

    // ------------------------------------------------------------------ pulls

    @Override
    public List<ScmPull> listOpenPulls(String fullName) {
        List<ScmPull> out = new ArrayList<>();
        for (JsonNode n : get("/repos/" + fullName + "/pulls?state=open&per_page=50&sort=updated&direction=desc")) {
            out.add(toPull(n));
        }
        return out;
    }

    @Override
    public ScmPull getPull(String fullName, int number) {
        return toPull(get("/repos/" + fullName + "/pulls/" + number));
    }

    @Override
    public List<ScmFile> pullFiles(String fullName, int number) {
        List<ScmFile> out = new ArrayList<>();
        for (int page = 1; page <= 3; page++) {
            JsonNode arr = get("/repos/" + fullName + "/pulls/" + number + "/files?per_page=100&page=" + page);
            for (JsonNode n : arr) {
                out.add(toFile(n));
            }
            if (arr.size() < 100) {
                break;
            }
        }
        return out;
    }

    @Override
    public ScmCompare compare(String fullName, String base, String head) {
        JsonNode n = get("/repos/" + fullName + "/compare/" + base + "..." + head);
        List<ScmFile> files = new ArrayList<>();
        for (JsonNode f : n.path("files")) {
            files.add(toFile(f));
        }
        return new ScmCompare(n.path("merge_base_commit").path("sha").asText(null), files);
    }

    // ------------------------------------------------------------------ content

    @Override
    public String fileContent(String fullName, String path, String ref) {
        HttpResponse<String> r = sendString("GET", "/repos/" + fullName + "/contents/" + encodePath(path) + "?ref=" + enc(ref), null, RAW);
        if (r.statusCode() == 404) {
            return null;
        }
        check(r.statusCode(), r.body(), "GET contents " + path);
        return r.body();
    }

    @Override
    public List<String> listTree(String fullName, String sha) {
        JsonNode n = get("/repos/" + fullName + "/git/trees/" + sha + "?recursive=1");
        List<String> out = new ArrayList<>();
        for (JsonNode e : n.path("tree")) {
            if ("blob".equals(e.path("type").asText())) {
                out.add(e.path("path").asText());
            }
        }
        return out;
    }

    @Override
    public Map<String, String> downloadSources(String fullName, String sha, Predicate<String> include, int maxFiles, long maxChars) {
        Map<String, String> out = new LinkedHashMap<>();
        HttpRequest request = request("/repos/" + fullName + "/zipball/" + sha, JSON).GET().build();
        try {
            HttpResponse<InputStream> r = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (r.statusCode() >= 300) {
                throw new ScmException(r.statusCode(), "Downloading " + fullName + " failed (HTTP " + r.statusCode() + ")");
            }
            long total = 0;
            try (ZipInputStream zip = new ZipInputStream(r.body())) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null && out.size() < maxFiles && total < maxChars) {
                    if (entry.isDirectory()) {
                        continue;
                    }
                    String name = entry.getName();
                    int slash = name.indexOf('/');
                    String path = slash >= 0 ? name.substring(slash + 1) : name;
                    if (path.isEmpty() || !include.test(path)) {
                        continue;
                    }
                    byte[] bytes = readLimited(zip);
                    if (bytes == null) {
                        continue;
                    }
                    String text = new String(bytes, StandardCharsets.UTF_8);
                    total += text.length();
                    out.put(path, text);
                }
            }
            return out;
        } catch (IOException e) {
            throw new ScmException(0, "Downloading " + fullName + " failed: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScmException(0, "Interrupted");
        }
    }

    @Override
    public List<String> searchCode(String fullName, String query) {
        List<String> out = new ArrayList<>();
        try {
            JsonNode n = get("/search/code?per_page=10&q=" + enc(query + " repo:" + fullName));
            for (JsonNode item : n.path("items")) {
                out.add(item.path("path").asText());
            }
        } catch (ScmException e) {
            // code search is rate limited / unavailable on some repos: treat as no result
        }
        return out;
    }

    // ------------------------------------------------------------------ writes

    @Override
    public String commitFiles(String fullName, String branch, Map<String, String> files, String message, boolean createOrphanIfMissing) {
        String repoPath = "/repos/" + fullName;
        JsonNode ref = getOrNull(repoPath + "/git/ref/heads/" + encodePath(branch));
        if (ref == null && !createOrphanIfMissing) {
            throw new ScmException(404, "Branch " + branch + " does not exist");
        }
        String parentSha = ref == null ? null : ref.path("object").path("sha").asText();
        String baseTree = parentSha == null ? null : get(repoPath + "/git/commits/" + parentSha).path("tree").path("sha").asText();

        ObjectNode treeBody = mapper.createObjectNode();
        if (baseTree != null) {
            treeBody.put("base_tree", baseTree);
        }
        ArrayNode entries = treeBody.putArray("tree");
        for (Map.Entry<String, String> f : files.entrySet()) {
            if (f.getValue() == null && baseTree == null) {
                continue;
            }
            ObjectNode e = entries.addObject();
            e.put("path", f.getKey());
            e.put("mode", "100644");
            e.put("type", "blob");
            if (f.getValue() == null) {
                e.putNull("sha");
            } else {
                e.put("content", f.getValue());
            }
        }
        String treeSha = send("POST", repoPath + "/git/trees", treeBody).path("sha").asText();

        ObjectNode commitBody = mapper.createObjectNode();
        commitBody.put("message", message);
        commitBody.put("tree", treeSha);
        ArrayNode parents = commitBody.putArray("parents");
        if (parentSha != null) {
            parents.add(parentSha);
        }
        String commitSha = send("POST", repoPath + "/git/commits", commitBody).path("sha").asText();

        if (ref == null) {
            ObjectNode refBody = mapper.createObjectNode();
            refBody.put("ref", "refs/heads/" + branch);
            refBody.put("sha", commitSha);
            send("POST", repoPath + "/git/refs", refBody);
        } else {
            ObjectNode refBody = mapper.createObjectNode();
            refBody.put("sha", commitSha);
            refBody.put("force", false);
            send("PATCH", repoPath + "/git/refs/heads/" + encodePath(branch), refBody);
        }
        return commitSha;
    }

    @Override
    public void createBranch(String fullName, String branch, String fromSha) {
        ObjectNode body = mapper.createObjectNode();
        body.put("ref", "refs/heads/" + branch);
        body.put("sha", fromSha);
        send("POST", "/repos/" + fullName + "/git/refs", body);
    }

    @Override
    public ScmPullRef createPull(String fullName, String head, String base, String title, String body) {
        ObjectNode req = mapper.createObjectNode();
        req.put("title", title);
        req.put("head", head);
        req.put("base", base);
        req.put("body", body);
        JsonNode n = send("POST", "/repos/" + fullName + "/pulls", req);
        return new ScmPullRef(n.path("number").asInt(), n.path("html_url").asText());
    }

    @Override
    public String postReview(String fullName, int number, String commitSha, String body, List<ScmReviewComment> comments) {
        ObjectNode req = mapper.createObjectNode();
        req.put("commit_id", commitSha);
        req.put("body", body);
        req.put("event", "COMMENT");
        ArrayNode arr = req.putArray("comments");
        for (ScmReviewComment c : comments) {
            ObjectNode o = arr.addObject();
            o.put("path", c.path());
            o.put("line", c.line());
            o.put("side", "RIGHT");
            o.put("body", c.body());
        }
        return send("POST", "/repos/" + fullName + "/pulls/" + number + "/reviews", req).path("id").asText();
    }

    @Override
    public String postIssueComment(String fullName, int number, String body) {
        ObjectNode req = mapper.createObjectNode();
        req.put("body", body);
        return send("POST", "/repos/" + fullName + "/issues/" + number + "/comments", req).path("id").asText();
    }

    // ------------------------------------------------------------------ mapping

    private ScmRepo toRepo(JsonNode n) {
        return new ScmRepo(n.path("id").asText(), n.path("full_name").asText(), n.path("default_branch").asText("main"),
                n.path("language").asText(null), n.path("permissions").path("push").asBoolean(false), n.path("private").asBoolean(false));
    }

    private ScmPull toPull(JsonNode n) {
        return new ScmPull(n.path("number").asInt(), n.path("title").asText(), n.path("user").path("login").asText(),
                n.path("base").path("ref").asText(), n.path("base").path("sha").asText(),
                n.path("head").path("ref").asText(), n.path("head").path("sha").asText(),
                n.path("html_url").asText(), n.path("updated_at").asText(), n.path("draft").asBoolean(false));
    }

    private ScmFile toFile(JsonNode n) {
        return new ScmFile(n.path("filename").asText(), n.path("status").asText(), n.path("patch").asText(null),
                n.path("additions").asInt(), n.path("deletions").asInt(), n.path("previous_filename").asText(null));
    }

    // ------------------------------------------------------------------ http

    private JsonNode get(String path) {
        return send("GET", path, null);
    }

    private JsonNode getOrNull(String path) {
        HttpResponse<String> r = sendString("GET", path, null, JSON);
        if (r.statusCode() == 404) {
            return null;
        }
        check(r.statusCode(), r.body(), "GET " + path);
        return parse(r.body());
    }

    private JsonNode send(String method, String path, Object body) {
        HttpResponse<String> r = sendString(method, path, body, JSON);
        check(r.statusCode(), r.body(), method + " " + path);
        return parse(r.body());
    }

    private HttpResponse<String> sendString(String method, String path, Object body, String accept) {
        try {
            HttpRequest.Builder b = request(path, accept);
            if (body == null) {
                b.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                b.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
            }
            return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ScmException(0, method + " " + path + " failed: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScmException(0, "Interrupted");
        }
    }

    private HttpRequest.Builder request(String pathOrUrl, String accept) {
        String url = pathOrUrl.startsWith("http") ? pathOrUrl : apiUrl + pathOrUrl;
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(TIMEOUT)
                .header("Authorization", "Bearer " + token)
                .header("Accept", accept)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "ai-pr-reviewer");
    }

    private JsonNode parse(String body) {
        try {
            return body == null || body.isBlank() ? mapper.createObjectNode() : mapper.readTree(body);
        } catch (IOException e) {
            throw new ScmException(0, "Invalid JSON from GitHub");
        }
    }

    private static void check(int status, String body, String what) {
        if (status >= 300) {
            String msg = body == null ? "" : body;
            if (msg.length() > 300) {
                msg = msg.substring(0, 300);
            }
            throw new ScmException(status, what + " failed (HTTP " + status + "): " + msg);
        }
    }

    private static byte[] readLimited(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > MAX_FILE_BYTES) {
                return null;
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private static String encodePath(String path) {
        StringBuilder sb = new StringBuilder();
        for (String seg : path.split("/")) {
            if (sb.length() > 0) {
                sb.append('/');
            }
            sb.append(enc(seg).replace("+", "%20"));
        }
        return sb.toString();
    }
}
