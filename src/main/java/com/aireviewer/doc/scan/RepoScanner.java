package com.aireviewer.doc.scan;

import com.aireviewer.common.util.ApiRef;
import com.aireviewer.common.util.Glob;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.expr.*;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Deterministic facts about a code base (parser, not AI): classes, Spring roles, endpoints provided,
 * APIs consumed (Feign / HTTP clients) and module boundaries. AI only writes prose on top of these.
 */
@Component
public class RepoScanner {

    private static final Pattern URL_LITERAL = Pattern.compile("^(https?://[^/\\s]+)?/[A-Za-z0-9_\\-{}/.]+$");
    private static final Set<String> HTTP_CLIENT_TYPES = Set.of("RestTemplate", "WebClient", "RestClient", "HttpClient");
    private static final Map<String, String> MAPPINGS = Map.of(
            "GetMapping", "GET", "PostMapping", "POST", "PutMapping", "PUT",
            "DeleteMapping", "DELETE", "PatchMapping", "PATCH", "RequestMapping", "ANY");
    private static final List<String> ROLE_ORDER = List.of("controller", "client", "service", "repository", "entity", "config", "component", "other");

    public record ConsumedApi(String service, String api, String via) {
    }

    public record JavaClassInfo(String path, String pkg, String name, String role, List<String> annotations,
                                List<String> endpoints, List<ConsumedApi> consumes, List<String> methods) {
    }

    public record RepoScan(String basePackage, List<JavaClassInfo> classes, Map<String, List<String>> moduleGlobs,
                           List<String> buildFiles, List<String> allPaths, Set<String> layers) {

        public List<JavaClassInfo> classesIn(String module) {
            List<String> globs = moduleGlobs.getOrDefault(module, List.of());
            return classes.stream().filter(c -> Glob.matchesAny(globs, c.path())).collect(Collectors.toList());
        }

        public List<String> provided(List<JavaClassInfo> list) {
            return list.stream().flatMap(c -> c.endpoints().stream()).distinct().sorted().collect(Collectors.toList());
        }

        public List<ConsumedApi> consumed(List<JavaClassInfo> list) {
            Map<String, ConsumedApi> unique = new LinkedHashMap<>();
            list.forEach(c -> c.consumes().forEach(api -> unique.putIfAbsent(api.service() + "|" + api.api(), api)));
            return new ArrayList<>(unique.values());
        }
    }

    public RepoScan scan(Map<String, String> sources, int maxModules) {
        List<JavaClassInfo> classes = new ArrayList<>();
        List<String> buildFiles = new ArrayList<>();
        for (Map.Entry<String, String> e : sources.entrySet()) {
            String path = e.getKey();
            if (isBuildFile(path)) {
                buildFiles.add(path);
            }
            if (path.endsWith(".java") && !isTest(path)) {
                JavaClassInfo info = scanJava(path, e.getValue());
                if (info != null) {
                    classes.add(info);
                }
            }
        }
        String base = commonPackage(classes.stream().map(JavaClassInfo::pkg).filter(p -> !p.isEmpty()).collect(Collectors.toList()));
        Map<String, List<String>> modules = classes.isEmpty()
                ? directoryModules(sources.keySet(), maxModules)
                : packageModules(classes, base, maxModules);
        Set<String> layers = classes.stream().map(JavaClassInfo::role)
                .filter(r -> !"other".equals(r) && !"component".equals(r) && !"config".equals(r))
                .collect(Collectors.toCollection(TreeSet::new));
        return new RepoScan(base, classes, modules, buildFiles, new ArrayList<>(sources.keySet()), layers);
    }

    /** Parses one Java file; null when it cannot be parsed. */
    public JavaClassInfo scanJava(String path, String content) {
        JavaParser parser = new JavaParser(new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17));
        ParseResult<CompilationUnit> result = parser.parse(content);
        if (result.getResult().isEmpty()) {
            return null;
        }
        CompilationUnit cu = result.getResult().get();
        if (cu.getTypes().isEmpty()) {
            return null;
        }
        TypeDeclaration<?> type = cu.getPrimaryType().orElse(cu.getType(0));
        String pkg = cu.getPackageDeclaration().map(p -> p.getNameAsString()).orElse("");
        List<String> annotations = type.getAnnotations().stream().map(AnnotationExpr::getNameAsString).collect(Collectors.toList());
        String role = role(type, annotations);
        List<String> imports = cu.getImports().stream().map(i -> i.getNameAsString()).collect(Collectors.toList());

        String feignService = null;
        String basePath = "";
        for (AnnotationExpr a : type.getAnnotations()) {
            String n = a.getNameAsString();
            if ("RequestMapping".equals(n)) {
                basePath = first(values(a, "value", "path"));
            }
            if ("FeignClient".equals(n)) {
                feignService = first(values(a, "name", "value", "url", "contextId"));
                basePath = first(values(a, "path"));
            }
        }

        List<String> endpoints = new ArrayList<>();
        List<ConsumedApi> consumes = new ArrayList<>();
        List<String> methods = new ArrayList<>();
        for (MethodDeclaration m : type.getMethods()) {
            if (methods.size() < 40) {
                methods.add(m.getNameAsString());
            }
            for (AnnotationExpr a : m.getAnnotations()) {
                String httpMethod = MAPPINGS.get(a.getNameAsString());
                if (httpMethod == null) {
                    continue;
                }
                if ("ANY".equals(httpMethod)) {
                    String explicit = requestMethod(a);
                    httpMethod = explicit == null ? "ANY" : explicit;
                }
                List<String> paths = values(a, "value", "path");
                if (paths.isEmpty()) {
                    paths = List.of("");
                }
                for (String p : paths) {
                    String api = ApiRef.of(httpMethod, basePath + "/" + p);
                    if ("controller".equals(role)) {
                        endpoints.add(api);
                    } else if (feignService != null) {
                        consumes.add(new ConsumedApi(feignService, api, "feign"));
                    }
                }
            }
        }
        if (imports.stream().anyMatch(i -> HTTP_CLIENT_TYPES.contains(i.substring(i.lastIndexOf('.') + 1)))) {
            for (StringLiteralExpr s : cu.findAll(StringLiteralExpr.class)) {
                String v = s.asString();
                if (URL_LITERAL.matcher(v).matches() && v.length() > 2) {
                    String service = "external";
                    String p = v;
                    if (v.startsWith("http")) {
                        int pathStart = v.indexOf('/', v.indexOf("//") + 2);
                        service = v.substring(v.indexOf("//") + 2, pathStart);
                        p = v.substring(pathStart);
                    }
                    consumes.add(new ConsumedApi(service, ApiRef.of("ANY", p), "http"));
                }
            }
        }
        return new JavaClassInfo(path, pkg, type.getNameAsString(), role, annotations, endpoints, consumes, methods);
    }

    public static int roleRank(String role) {
        int i = ROLE_ORDER.indexOf(role);
        return i < 0 ? ROLE_ORDER.size() : i;
    }

    // ------------------------------------------------------------------ modules

    private Map<String, List<String>> packageModules(List<JavaClassInfo> classes, String base, int maxModules) {
        Map<String, List<JavaClassInfo>> byModule = new LinkedHashMap<>();
        for (JavaClassInfo c : classes) {
            String module = moduleOf(c.pkg(), base);
            byModule.computeIfAbsent(module, k -> new ArrayList<>()).add(c);
        }
        Map<String, List<String>> globs = new LinkedHashMap<>();
        for (Map.Entry<String, List<JavaClassInfo>> e : byModule.entrySet()) {
            Set<String> g = new LinkedHashSet<>();
            for (JavaClassInfo c : e.getValue()) {
                g.add(globFor(c, base, e.getKey()));
            }
            globs.put(e.getKey(), new ArrayList<>(g));
        }
        return capModules(globs, byModule.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, x -> x.getValue().size())), maxModules);
    }

    private Map<String, List<String>> directoryModules(Collection<String> paths, int maxModules) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String p : paths) {
            int slash = p.indexOf('/');
            if (slash <= 0 || p.startsWith(".") || p.startsWith("docs/")) {
                continue;
            }
            counts.merge(p.substring(0, slash), 1, Integer::sum);
        }
        Map<String, List<String>> globs = new LinkedHashMap<>();
        counts.keySet().forEach(dir -> globs.put(dir, List.of(dir + "/**")));
        return capModules(globs, counts, maxModules);
    }

    private static Map<String, List<String>> capModules(Map<String, List<String>> globs, Map<String, Integer> sizes, int maxModules) {
        if (globs.size() <= maxModules) {
            return globs;
        }
        List<String> ordered = new ArrayList<>(globs.keySet());
        ordered.sort((a, b) -> Integer.compare(sizes.getOrDefault(b, 0), sizes.getOrDefault(a, 0)));
        Map<String, List<String>> out = new LinkedHashMap<>();
        List<String> misc = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            String m = ordered.get(i);
            if (i < maxModules - 1) {
                out.put(m, globs.get(m));
            } else {
                misc.addAll(globs.get(m));
            }
        }
        out.put("misc", misc);
        return out;
    }

    private static String moduleOf(String pkg, String base) {
        if (pkg.equals(base) || pkg.isEmpty()) {
            return "core";
        }
        String rest = base.isEmpty() ? pkg : pkg.substring(base.length() + 1);
        int dot = rest.indexOf('.');
        return dot < 0 ? rest : rest.substring(0, dot);
    }

    private static String globFor(JavaClassInfo c, String base, String module) {
        String dir = c.path().contains("/") ? c.path().substring(0, c.path().lastIndexOf('/')) : "";
        if ("core".equals(module)) {
            return dir.isEmpty() ? "*.java" : dir + "/*";
        }
        String modulePkgPath = (base.isEmpty() ? module : base.replace('.', '/') + "/" + module);
        int idx = c.path().indexOf(modulePkgPath + "/");
        if (idx < 0) {
            return dir + "/**";
        }
        return c.path().substring(0, idx + modulePkgPath.length()) + "/**";
    }

    private static String commonPackage(List<String> packages) {
        if (packages.isEmpty()) {
            return "";
        }
        String[] prefix = packages.get(0).split("\\.");
        int len = prefix.length;
        for (String p : packages) {
            String[] parts = p.split("\\.");
            int i = 0;
            while (i < len && i < parts.length && parts[i].equals(prefix[i])) {
                i++;
            }
            len = i;
        }
        // keep at least one segment below the common root for module names
        if (len > 0 && packages.stream().allMatch(p -> p.split("\\.").length == prefix.length) && packages.stream().distinct().count() == 1) {
            len = Math.max(0, len - 1);
        }
        return String.join(".", Arrays.copyOf(prefix, len));
    }

    // ------------------------------------------------------------------ helpers

    private static String role(TypeDeclaration<?> type, List<String> annotations) {
        if (annotations.contains("RestController") || annotations.contains("Controller")) {
            return "controller";
        }
        if (annotations.contains("FeignClient")) {
            return "client";
        }
        if (annotations.contains("Service")) {
            return "service";
        }
        if (annotations.contains("Repository")) {
            return "repository";
        }
        if (type instanceof ClassOrInterfaceDeclaration c && c.getExtendedTypes().stream()
                .anyMatch(t -> t.getNameAsString().endsWith("Repository"))) {
            return "repository";
        }
        if (annotations.contains("Entity") || annotations.contains("Table") || annotations.contains("Document")) {
            return "entity";
        }
        if (annotations.contains("Configuration")) {
            return "config";
        }
        if (annotations.contains("Component")) {
            return "component";
        }
        return "other";
    }

    private static List<String> values(AnnotationExpr a, String... keys) {
        List<String> out = new ArrayList<>();
        if (a instanceof SingleMemberAnnotationExpr s) {
            if (Arrays.asList(keys).contains("value")) {
                literals(s.getMemberValue(), out);
            }
        } else if (a instanceof NormalAnnotationExpr n) {
            for (MemberValuePair pair : n.getPairs()) {
                if (Arrays.asList(keys).contains(pair.getNameAsString())) {
                    literals(pair.getValue(), out);
                }
            }
        }
        return out;
    }

    private static String requestMethod(AnnotationExpr a) {
        if (a instanceof NormalAnnotationExpr n) {
            for (MemberValuePair pair : n.getPairs()) {
                if ("method".equals(pair.getNameAsString())) {
                    String text = pair.getValue().toString();
                    String last = text.replaceAll("[{}\\s]", "");
                    if (last.contains(",")) {
                        last = last.substring(0, last.indexOf(','));
                    }
                    return last.substring(last.lastIndexOf('.') + 1);
                }
            }
        }
        return null;
    }

    private static void literals(Expression e, List<String> out) {
        if (e instanceof StringLiteralExpr s) {
            out.add(s.asString());
        } else if (e instanceof ArrayInitializerExpr arr) {
            arr.getValues().forEach(v -> literals(v, out));
        }
    }

    private static String first(List<String> list) {
        return list.isEmpty() ? "" : list.get(0);
    }

    private static boolean isTest(String path) {
        return path.contains("/test/") || path.contains("/tests/");
    }

    private static boolean isBuildFile(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return name.equals("pom.xml") || name.startsWith("build.gradle") || name.equals("package.json") || name.startsWith("settings.gradle");
    }
}
