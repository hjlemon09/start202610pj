package com.tools.antbuild;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Scans folders for Ant build files and writes: pseudo-code outlines, definitions, calls, properties, keyword hits with
 * the call chains that reach them (trace.md) and the forward call tree of chosen start targets.
 */
public final class AntBuildAnalyzer {
    public record Options(List<Path> roots, List<String> keywords, List<String> startTargets, Set<String> excludedDirs,
                          int maxChains, int maxDepth, Path outRoot) {
    }

    public record Result(Path reportDir, int scannedXml, int antFiles, int targets, int macros, int calls,
                         int unresolvedCalls, Map<String, Integer> hitsByKeyword, Map<String, Integer> startTargetsFound,
                         int problems) {
        public boolean complete() {
            return problems == 0;
        }
    }

    record Problem(String file, String kind, String detail) {
    }

    private AntBuildAnalyzer() {
    }

    public static Result run(Options o, Consumer<String> log) throws IOException {
        List<AntFile> files = new ArrayList<>();
        List<Problem> problems = new ArrayList<>();
        int[] scanned = {0};
        List<Path> roots = o.roots().stream().map(p -> p.toAbsolutePath().normalize()).toList();
        Set<String> excluded = new HashSet<>();
        for (String s : o.excludedDirs()) excluded.add(s.toLowerCase(Locale.ROOT));
        for (Path root : roots) {
            String prefix = roots.size() > 1 ? (root.getFileName() == null ? root.toString() : root.getFileName().toString()) + "/" : "";
            if (Files.isRegularFile(root)) {
                consider(root, root.getFileName().toString(), files, problems, scanned);
            } else if (Files.isDirectory(root)) {
                log.accept("[info] scanning " + root);
                Files.walkFileTree(root, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                        if (!dir.equals(root) && (attrs.isSymbolicLink() || attrs.isOther()
                                || excluded.contains(dir.getFileName().toString().toLowerCase(Locale.ROOT))))
                            return FileVisitResult.SKIP_SUBTREE;
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                        if (attrs.isRegularFile() && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xml"))
                            consider(file, prefix + root.relativize(file).toString().replace('\\', '/'), files, problems, scanned);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path file, IOException e) {
                        problems.add(new Problem(prefix + root.relativize(file).toString().replace('\\', '/'), "READ_ERROR",
                                String.valueOf(e)));
                        return FileVisitResult.CONTINUE;
                    }
                });
            } else {
                problems.add(new Problem(root.toString(), "ROOT_NOT_FOUND", "no such file or folder"));
            }
        }
        files.sort(Comparator.comparing(f -> f.rel));
        log.accept("[info] " + scanned[0] + " XML files read, " + files.size() + " Ant build files");

        AntModel model = new AntModel(files);
        Path dir = o.outRoot().resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_"
                + UUID.randomUUID().toString().substring(0, 8));
        Files.createDirectories(dir);

        write(dir.resolve("build-map.html"), BuildMap.render(model, roots));
        writeOutlines(model, dir);
        writeFiles(model, dir);
        writeDefinitions(model, dir);
        writeCalls(model, dir);
        writeProperties(model, dir);

        Map<String, Integer> hitsByKeyword = new LinkedHashMap<>();
        Map<String, List<AntModel.Hit>> hits = new LinkedHashMap<>();
        for (String k : o.keywords()) {
            if (k.isBlank()) continue;
            List<AntModel.Hit> h = model.search(k);
            hits.put(k, h);
            hitsByKeyword.put(k, h.size());
        }
        writeHits(model, hits, o, dir);
        if (!hits.isEmpty()) writeTrace(model, hits, o, roots, dir);

        Map<String, Integer> found = new LinkedHashMap<>();
        for (String t : o.startTargets()) {
            if (t.isBlank()) continue;
            List<AntModel.Def> defs = model.targetsByName.getOrDefault(t, List.of());
            found.put(t, defs.size());
            if (defs.isEmpty()) problems.add(new Problem("", "START_TARGET_NOT_FOUND", t));
            write(dir.resolve("calltree-" + t.replaceAll("[^A-Za-z0-9._-]", "_") + ".txt"),
                    new CallTree(model, o.maxDepth()).render(t));
        }

        int targets = 0, macros = 0;
        for (AntModel.Def d : model.defs) {
            if (d.kind.equals("target") || d.kind.equals("extension-point")) targets++;
            else if (d.kind.equals("macrodef") || d.kind.equals("presetdef") || d.kind.equals("scriptdef")) macros++;
        }
        int unresolved = (int) model.calls.stream().filter(c -> c.targets.isEmpty()).count();

        try (BufferedWriter out = Csv.writer(dir.resolve("problems.csv"))) {
            Csv.row(out, "file", "kind", "detail");
            for (Problem p : problems) Csv.row(out, p.file(), p.kind(), p.detail());
        }
        Result r = new Result(dir, scanned[0], files.size(), targets, macros, model.calls.size(), unresolved,
                hitsByKeyword, found, problems.size());
        try (BufferedWriter out = Csv.writer(dir.resolve("summary.csv"))) {
            Csv.row(out, "item", "value");
            Csv.row(out, "roots", String.join("; ", roots.stream().map(Path::toString).toList()));
            Csv.row(out, "excluded_dirs", String.join("; ", o.excludedDirs()));
            Csv.row(out, "xml_files_read", r.scannedXml());
            Csv.row(out, "ant_files", r.antFiles());
            Csv.row(out, "targets", r.targets());
            Csv.row(out, "macros", r.macros());
            Csv.row(out, "calls", r.calls());
            Csv.row(out, "calls_not_resolved", r.unresolvedCalls());
            for (Map.Entry<String, Integer> e : hitsByKeyword.entrySet()) Csv.row(out, "hits:" + e.getKey(), e.getValue());
            for (Map.Entry<String, Integer> e : found.entrySet()) Csv.row(out, "start_target:" + e.getKey(), e.getValue());
            Csv.row(out, "problems", r.problems());
        }
        return r;
    }

    private static void consider(Path file, String rel, List<AntFile> files, List<Problem> problems, int[] scanned) {
        scanned[0]++;
        try {
            if (!AntXmlReader.looksLikeProject(file)) return;
            XmlNode root = AntXmlReader.read(file);
            if (root != null) files.add(new AntFile(file.toAbsolutePath().normalize(), rel, root));
        } catch (Exception e) {
            problems.add(new Problem(rel, "PARSE_ERROR", e.getMessage() == null ? e.toString() : e.getMessage()));
        }
    }

    // ------------------------------------------------------------------ reports

    private static void writeOutlines(AntModel m, Path dir) throws IOException {
        Outline outline = new Outline(m, Set.of(), List.of());
        for (AntFile f : m.files) write(dir.resolve("outline").resolve(f.rel + ".txt"), outline.file(f));
    }

    private static void writeFiles(AntModel m, Path dir) throws IOException {
        try (BufferedWriter out = Csv.writer(dir.resolve("files.csv"))) {
            Csv.row(out, "file", "project", "default_target", "basedir", "imports", "targets", "macros", "task_definitions",
                    "outline_file", "path");
            for (AntFile f : m.files) {
                List<String> imports = new ArrayList<>();
                for (XmlNode c : f.root.children)
                    if (c.local().equals("import") || c.local().equals("include"))
                        imports.add(AntModel.first(c.attr("file"), Outline.attrsInline(c, Set.of())));
                int t = 0, mac = 0, task = 0;
                for (AntModel.Def d : m.defs) {
                    if (d.file != f) continue;
                    if (d.kind.equals("target") || d.kind.equals("extension-point")) t++;
                    else if (AntModel.BODY_KINDS.contains(d.kind)) mac++;
                    else task++;
                }
                Csv.row(out, f.rel, f.project(), f.root.attr("default"), f.root.attr("basedir"), String.join("; ", imports),
                        t, mac, task, "outline/" + f.rel + ".txt", f.path);
            }
        }
    }

    private static void writeDefinitions(AntModel m, Path dir) throws IOException {
        List<AntModel.Def> defs = new ArrayList<>(m.defs);
        for (AntFile f : m.files) {
            AntModel.Def top = m.topByFile.get(f);
            if (!top.calls.isEmpty()) defs.add(top);
        }
        defs.sort(Comparator.comparing((AntModel.Def d) -> d.file.rel).thenComparingInt(AntModel.Def::line));
        try (BufferedWriter out = Csv.writer(dir.resolve("definitions.csv"))) {
            Csv.row(out, "kind", "name", "file", "line", "depends", "if", "unless", "extension_of", "description",
                    "parameters", "class_or_resource", "callers", "caller_names", "calls", "path");
            for (AntModel.Def d : defs) {
                XmlNode n = d.node;
                Set<String> callers = new LinkedHashSet<>();
                for (AntModel.Call c : d.callers) callers.add(m.label(c.from));
                String params = Set.of("macrodef", "scriptdef").contains(d.kind) ? Outline.macroParams(n) : "";
                String cls = d.kind.startsWith("taskdef") || d.kind.startsWith("typedef")
                        ? AntModel.first(n.attr("classname"), n.attr("resource"), n.attr("file"), "")
                        : d.kind.equals("scriptdef") ? AntModel.first(n.attr("language"), "") : "";
                boolean target = d.kind.equals("target") || d.kind.equals("extension-point");
                Csv.row(out, d.kind, d.name, d.file.rel, d.line(), target ? n.attr("depends") : "", target ? n.attr("if") : "",
                        target ? n.attr("unless") : "", target ? n.attr("extensionOf") : "", n.attr("description"), params,
                        cls, callers.size(), String.join("; ", callers), d.calls.size(), d.file.path);
            }
        }
    }

    private static void writeCalls(AntModel m, Path dir) throws IOException {
        try (BufferedWriter out = Csv.writer(dir.resolve("calls.csv"))) {
            Csv.row(out, "from_kind", "from_name", "from_file", "call_line", "call_type", "to_name", "resolved", "to",
                    "condition", "from_path");
            for (AntModel.Call c : m.calls) {
                List<String> to = new ArrayList<>();
                for (AntModel.Def t : c.targets) {
                    if (to.size() == 20) {
                        to.add("... (+" + (c.targets.size() - 20) + ")");
                        break;
                    }
                    to.add(t.kind + " " + t.name + " (" + t.file.rel + ":" + t.line() + ")");
                }
                Csv.row(out, c.from.kind, c.from.name, c.from.file.rel, c.node.line, c.type, c.toName, c.resolved(),
                        String.join("; ", to), c.condition, c.from.file.path);
            }
        }
    }

    private static void writeProperties(AntModel m, Path dir) throws IOException {
        try (BufferedWriter out = Csv.writer(dir.resolve("properties.csv"))) {
            Csv.row(out, "property", "kind", "value", "file", "line", "enclosing_kind", "enclosing_name", "condition");
            for (AntModel.Prop p : m.props)
                Csv.row(out, p.name(), p.kind(), p.value(), p.node().file.rel, p.node().line, p.in().kind, p.in().name,
                        p.condition());
        }
    }

    private static void writeHits(AntModel m, Map<String, List<AntModel.Hit>> hits, Options o, Path dir) throws IOException {
        Map<AntModel.Def, String> chainCache = new IdentityHashMap<>();
        try (BufferedWriter out = Csv.writer(dir.resolve("hits.csv"))) {
            Csv.row(out, "keyword", "file", "line", "element", "matched_in", "matched_value", "enclosing_kind",
                    "enclosing_name", "enclosing_line", "condition", "reached_from", "path");
            for (List<AntModel.Hit> list : hits.values())
                for (AntModel.Hit h : list) {
                    String chains = chainCache.computeIfAbsent(h.def(), d -> {
                        AntModel.Chains c = m.chains(d, o.maxChains(), o.maxDepth());
                        return String.join(" | ", c.list().stream().map(m::chainText).toList())
                                + (c.truncated() ? " | ..." : "");
                    });
                    Csv.row(out, h.keyword(), h.node().file.rel, h.node().line, h.node().name, h.matchedIn(), h.value(),
                            h.def().kind, h.def().name, h.def().line(), h.condition(), chains, h.node().file.path);
                }
        }
    }

    private static void writeTrace(AntModel m, Map<String, List<AntModel.Hit>> hits, Options o, List<Path> roots, Path dir)
            throws IOException {
        StringBuilder md = new StringBuilder();
        md.append("# Ant 빌드 추적 결과\n\n");
        md.append("- 분석 루트: ").append(String.join(", ", roots.stream().map(p -> "`" + p + "`").toList())).append('\n');
        md.append("- Ant 빌드 파일: ").append(m.files.size()).append("개\n");
        md.append("- 키워드: ").append(String.join(", ", hits.keySet().stream().map(k -> "`" + k + "`").toList()))
                .append("\n\n");
        md.append("""
                ## 읽는 법

                - 각 절은 키워드가 나온 **정의 하나**(target, macrodef 등)입니다.
                - **호출 경로**는 빌드 시작점(바깥)에서 그 정의(안쪽)까지 이어지는 호출 순서입니다. `name()`은 macrodef입니다.
                - 코드 블록은 XML을 의사 코드로 바꾼 것입니다. 왼쪽 숫자는 원본 줄 번호이고, `>>`는 키워드가 나온 줄입니다.
                - `IF isset(property=x)`는 프로퍼티 `x`가 정의되어 있을 때만 실행된다는 뜻입니다.
                - 호출 경로를 찾지 못한 정의는 빌드 시작 target이거나, 이름이 `${...}`로 동적으로 정해지거나, Java 코드에서 호출될 수 있습니다.

                """);
        for (Map.Entry<String, List<AntModel.Hit>> e : hits.entrySet()) {
            String kw = e.getKey();
            Map<AntModel.Def, List<AntModel.Hit>> byDef = new LinkedHashMap<>();
            for (AntModel.Hit h : e.getValue()) byDef.computeIfAbsent(h.def(), d -> new ArrayList<>()).add(h);
            md.append("## 키워드 `").append(kw).append("`: 일치 ").append(e.getValue().size()).append("곳, 정의 ")
                    .append(byDef.size()).append("개\n\n");
            if (byDef.isEmpty()) md.append("일치하는 곳이 없습니다.\n\n");
            int i = 0;
            for (Map.Entry<AntModel.Def, List<AntModel.Hit>> de : byDef.entrySet()) {
                AntModel.Def d = de.getKey();
                List<AntModel.Hit> list = de.getValue();
                md.append("### ").append(kw).append(" #").append(++i).append(". ").append(AntModel.kindWord(d)).append(' ')
                        .append(d.kind.equals("file") ? d.file.rel : d.name).append("\n\n");
                md.append("- 파일: `").append(d.file.rel).append("` (").append(d.line()).append("행)\n");
                md.append("- 경로: `").append(d.file.path).append("`\n");
                Set<String> where = new LinkedHashSet<>();
                for (AntModel.Hit h : list)
                    where.add(h.node().line + "행 `" + h.node().name + "` (" + h.matchedIn() + ")");
                md.append("- 일치: ").append(String.join(", ", where)).append("\n\n");

                md.append("**호출 경로 (바깥 → 안쪽)**\n\n");
                AntModel.Chains c = m.chains(d, o.maxChains(), o.maxDepth());
                boolean any = false;
                for (List<AntModel.Def> chain : c.list()) {
                    if (chain.size() == 1) continue;
                    md.append("- ").append(m.chainText(chain)).append('\n');
                    any = true;
                }
                if (!any) md.append("- (이 정의를 호출하는 곳을 스캔한 파일에서 찾지 못했습니다.)\n");
                if (c.truncated())
                    md.append("- … 경로가 더 있습니다(최대 ").append(o.maxChains()).append("개, 깊이 ").append(o.maxDepth())
                            .append("까지 표시).\n");
                md.append('\n');

                Set<XmlNode> marks = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
                for (AntModel.Hit h : list) marks.add(h.node());
                Outline outline = new Outline(m, marks, List.of(kw.toLowerCase(Locale.ROOT)));
                md.append("```text\n");
                if (d.kind.equals("file")) {
                    Set<XmlNode> tops = new LinkedHashSet<>();
                    for (AntModel.Hit h : list) {
                        XmlNode t = h.node();
                        while (t.parent != null && t.parent.parent != null) t = t.parent;
                        tops.add(t);
                    }
                    for (XmlNode t : tops) md.append(outline.def(t));
                } else {
                    md.append(outline.def(d.node));
                }
                md.append("```\n\n");
            }
        }
        write(dir.resolve("trace.md"), md.toString());
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }
}
