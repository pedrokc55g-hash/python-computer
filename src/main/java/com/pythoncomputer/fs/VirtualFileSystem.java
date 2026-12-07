package com.pythoncomputer.fs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class VirtualFileSystem {
    public static final int MAX_FILES = 128;
    public static final int MAX_FILE_SIZE = 65536;

    public record Entry(String path, String name, boolean isDir, int depth) {}

    private final TreeMap<String, String> files = new TreeMap<>();
    private final TreeSet<String> dirs = new TreeSet<>();

    public VirtualFileSystem() {}

    public VirtualFileSystem(Map<String, String> initialFiles, List<String> initialDirs) {
        if (initialDirs != null) {
            for (String d : initialDirs) {
                String n = normalize(d);
                if (!n.isEmpty()) addDirWithParents(n);
            }
        }
        if (initialFiles != null) {
            for (Map.Entry<String, String> e : initialFiles.entrySet()) {
                String n = normalize(e.getKey());
                if (!n.isEmpty()) {
                    addParents(n);
                    files.put(n, e.getValue() != null ? e.getValue() : "");
                }
            }
        }
    }

    public static String normalize(String raw) {
        if (raw == null) return "";
        String p = raw.replace('\\', '/').trim();
        while (p.startsWith("/")) p = p.substring(1);
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        if (p.isEmpty()) return "";
        List<String> parts = new ArrayList<>();
        for (String seg : p.split("/")) {
            if (seg.isEmpty() || ".".equals(seg)) continue;
            if ("..".equals(seg)) {
                if (!parts.isEmpty()) parts.remove(parts.size() - 1);
                continue;
            }
            String clean = seg.replaceAll("[^a-zA-Z0-9._\\- ]", "_").trim();
            if (!clean.isEmpty()) parts.add(clean);
        }
        return String.join("/", parts);
    }

    public String readFile(String path) {
        String n = normalize(path);
        return files.get(n);
    }

    public boolean writeFile(String path, String content) {
        String n = normalize(path);
        if (n.isEmpty() || dirs.contains(n)) return false;
        if (!files.containsKey(n) && files.size() >= MAX_FILES) return false;
        String safe = content == null ? "" : content;
        if (safe.length() > MAX_FILE_SIZE) safe = safe.substring(0, MAX_FILE_SIZE);
        addParents(n);
        files.put(n, safe);
        return true;
    }

    public boolean mkdir(String path) {
        String n = normalize(path);
        if (n.isEmpty() || files.containsKey(n)) return false;
        addDirWithParents(n);
        return true;
    }

    public boolean delete(String path) {
        String n = normalize(path);
        if (n.isEmpty()) return false;
        boolean removed = files.remove(n) != null;
        if (dirs.remove(n)) {
            removed = true;
            String prefix = n + "/";
            files.keySet().removeIf(k -> k.startsWith(prefix));
            dirs.removeIf(k -> k.startsWith(prefix));
        }
        return removed;
    }

    public boolean rename(String oldPath, String newPath) {
        String o = normalize(oldPath);
        String n = normalize(newPath);
        if (o.isEmpty() || n.isEmpty() || o.equals(n)) return false;
        if (files.containsKey(n) || dirs.contains(n)) return false;

        if (files.containsKey(o)) {
            String content = files.remove(o);
            addParents(n);
            files.put(n, content);
            return true;
        }
        if (dirs.contains(o)) {
            if (n.startsWith(o + "/")) return false;
            dirs.remove(o);
            addDirWithParents(n);
            String oldPrefix = o + "/";
            String newPrefix = n + "/";

            List<String> subDirs = new ArrayList<>();
            for (String d : dirs) {
                if (d.startsWith(oldPrefix)) subDirs.add(d);
            }
            for (String d : subDirs) {
                dirs.remove(d);
                dirs.add(newPrefix + d.substring(oldPrefix.length()));
            }

            Map<String, String> movedFiles = new LinkedHashMap<>();
            List<String> toRemove = new ArrayList<>();
            for (Map.Entry<String, String> e : files.entrySet()) {
                if (e.getKey().startsWith(oldPrefix)) {
                    toRemove.add(e.getKey());
                    movedFiles.put(newPrefix + e.getKey().substring(oldPrefix.length()), e.getValue());
                }
            }
            for (String k : toRemove) files.remove(k);
            files.putAll(movedFiles);
            return true;
        }
        return false;
    }

    public boolean exists(String path) {
        String n = normalize(path);
        return n.isEmpty() || files.containsKey(n) || dirs.contains(n);
    }

    public boolean isDir(String path) {
        String n = normalize(path);
        return n.isEmpty() || dirs.contains(n);
    }

    public List<String> list(String dirPath) {
        String n = normalize(dirPath);
        String prefix = n.isEmpty() ? "" : n + "/";
        Set<String> childDirs = new TreeSet<>();
        Set<String> childFiles = new TreeSet<>();

        for (String d : dirs) {
            if (d.startsWith(prefix)) {
                String rest = d.substring(prefix.length());
                if (!rest.isEmpty() && !rest.contains("/")) {
                    childDirs.add(rest + "/");
                }
            }
        }
        for (String f : files.keySet()) {
            if (f.startsWith(prefix)) {
                String rest = f.substring(prefix.length());
                if (!rest.isEmpty() && !rest.contains("/")) {
                    childFiles.add(rest);
                }
            }
        }
        List<String> out = new ArrayList<>(childDirs);
        out.addAll(childFiles);
        return out;
    }

    public List<Entry> getTreeEntries(String prefixPath, int baseDepth) {
        List<Entry> out = new ArrayList<>();
        buildTree("", prefixPath, baseDepth, out);
        return out;
    }

    private void buildTree(String currentDir, String prefixPath, int depth, List<Entry> out) {
        String prefix = currentDir.isEmpty() ? "" : currentDir + "/";
        List<String> subDirs = new ArrayList<>();
        List<String> subFiles = new ArrayList<>();

        for (String d : dirs) {
            if (d.startsWith(prefix)) {
                String rest = d.substring(prefix.length());
                if (!rest.isEmpty() && !rest.contains("/")) subDirs.add(d);
            }
        }
        for (String f : files.keySet()) {
            if (f.startsWith(prefix)) {
                String rest = f.substring(prefix.length());
                if (!rest.isEmpty() && !rest.contains("/")) subFiles.add(f);
            }
        }
        Collections.sort(subDirs);
        Collections.sort(subFiles);

        for (String d : subDirs) {
            String name = d.contains("/") ? d.substring(d.lastIndexOf('/') + 1) : d;
            out.add(new Entry(prefixPath + d, name, true, depth));
            buildTree(d, prefixPath, depth + 1, out);
        }
        for (String f : subFiles) {
            String name = f.contains("/") ? f.substring(f.lastIndexOf('/') + 1) : f;
            out.add(new Entry(prefixPath + f, name, false, depth));
        }
    }

    public Map<String, String> getFilesMap() {
        return Collections.unmodifiableMap(files);
    }

    public List<String> getDirsList() {
        return new ArrayList<>(dirs);
    }

    public int getFileCount() {
        return files.size();
    }

    public boolean isEmpty() {
        return files.isEmpty() && dirs.isEmpty();
    }

    private void addParents(String path) {
        int idx = path.indexOf('/');
        while (idx >= 0) {
            dirs.add(path.substring(0, idx));
            idx = path.indexOf('/', idx + 1);
        }
    }

    private void addDirWithParents(String dir) {
        addParents(dir);
        dirs.add(dir);
    }

    public void clear() {
        files.clear();
        dirs.clear();
    }
}
