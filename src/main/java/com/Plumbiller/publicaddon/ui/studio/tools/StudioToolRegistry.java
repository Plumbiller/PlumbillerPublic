package com.Plumbiller.publicaddon.ui.studio.tools;

import java.io.File;
import java.lang.reflect.Modifier;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Discovers subfolders (subpackages) under {@code com.Plumbiller.publicaddon.ui.studio.tools}
 * and instantiates every {@link StudioTool} class inside them to build top-bar dropdowns.
 */
public final class StudioToolRegistry {
    private static final String BASE_PKG = "com.Plumbiller.publicaddon.ui.studio.tools";
    private static final String BASE_PATH = BASE_PKG.replace('.', '/') + "/";
    private static final List<String> CATEGORY_ORDER = List.of("tools", "edit", "layout", "view", "file", "world");

    public record Category(String key, String displayName, List<StudioTool> tools) {}

    private static List<Category> cachedCategories;

    private StudioToolRegistry() {}

    public static synchronized List<Category> getCategories() {
        if (cachedCategories != null) {
            return cachedCategories;
        }
        Map<String, List<StudioTool>> grouped = new LinkedHashMap<>();
        try {
            ClassLoader cl = StudioToolRegistry.class.getClassLoader();
            Enumeration<URL> resources = cl.getResources(BASE_PATH);
            while (resources.hasMoreElements()) {
                URL url = resources.nextElement();
                String protocol = url.getProtocol();
                if ("file".equals(protocol)) {
                    File baseDir = new File(URLDecoder.decode(url.getPath(), StandardCharsets.UTF_8));
                    scanDirectory(baseDir, cl, grouped);
                } else if ("jar".equals(protocol)) {
                    JarURLConnection conn = (JarURLConnection) url.openConnection();
                    try (JarFile jar = conn.getJarFile()) {
                        scanJar(jar, cl, grouped);
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        List<String> sortedKeys = new ArrayList<>(grouped.keySet());
        sortedKeys.sort((a, b) -> {
            int ia = CATEGORY_ORDER.indexOf(a);
            int ib = CATEGORY_ORDER.indexOf(b);
            if (ia >= 0 && ib >= 0) return Integer.compare(ia, ib);
            if (ia >= 0) return -1;
            if (ib >= 0) return 1;
            return a.compareToIgnoreCase(b);
        });

        List<Category> result = new ArrayList<>();
        for (String key : sortedKeys) {
            List<StudioTool> tools = grouped.get(key);
            tools.sort(Comparator.comparingInt(StudioTool::order).thenComparing(StudioTool::label));
            if (!tools.isEmpty()) {
                result.add(new Category(key, capitalize(key), List.copyOf(tools)));
            }
        }
        cachedCategories = List.copyOf(result);
        return cachedCategories;
    }

    private static void scanDirectory(File baseDir, ClassLoader cl, Map<String, List<StudioTool>> grouped) {
        File[] subDirs = baseDir.listFiles(File::isDirectory);
        if (subDirs == null) return;
        for (File dir : subDirs) {
            String category = dir.getName().toLowerCase(Locale.ROOT);
            File[] files = dir.listFiles((d, name) -> name.endsWith(".class") && !name.contains("$"));
            if (files == null) continue;
            for (File f : files) {
                String className = BASE_PKG + "." + dir.getName() + "." + f.getName().substring(0, f.getName().length() - 6);
                tryRegister(category, className, cl, grouped);
            }
        }
    }

    private static void scanJar(JarFile jar, ClassLoader cl, Map<String, List<StudioTool>> grouped) {
        Enumeration<JarEntry> entries = jar.entries();
        while (entries.hasMoreElements()) {
            JarEntry entry = entries.nextElement();
            String name = entry.getName();
            if (!name.startsWith(BASE_PATH) || !name.endsWith(".class") || name.contains("$")) {
                continue;
            }
            String rel = name.substring(BASE_PATH.length());
            int slash = rel.indexOf('/');
            if (slash <= 0 || rel.indexOf('/', slash + 1) >= 0) {
                continue; // only direct subfolders
            }
            String category = rel.substring(0, slash).toLowerCase(Locale.ROOT);
            String className = name.substring(0, name.length() - 6).replace('/', '.');
            tryRegister(category, className, cl, grouped);
        }
    }

    private static void tryRegister(String category, String className, ClassLoader cl, Map<String, List<StudioTool>> grouped) {
        try {
            Class<?> cls = Class.forName(className, false, cl);
            if (!StudioTool.class.isAssignableFrom(cls) || cls.isInterface() || Modifier.isAbstract(cls.getModifiers())) {
                return;
            }
            StudioTool instance = (StudioTool) cls.getDeclaredConstructor().newInstance();
            grouped.computeIfAbsent(category, k -> new ArrayList<>()).add(instance);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
