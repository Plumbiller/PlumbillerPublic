package com.Plumbiller.publicaddon.ui.info;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Loads and caches bundled PNG images referenced in info markdowns (e.g. ![alt](docs_assets/autorename.png)).
 * Safely ignores unsupported formats (such as GIF) or external URLs without crashing.
 */
public final class InfoImageCache {
    public record CachedImage(Identifier textureId, int width, int height) {
    }

    private final Map<String, Optional<CachedImage>> cache = new HashMap<>();
    private int nextTextureIndex = 0;

    public CachedImage getOrLoad(String rawTarget) {
        if (rawTarget == null || rawTarget.isBlank()) {
            return null;
        }
        String key = rawTarget.trim();
        Optional<CachedImage> existing = cache.get(key);
        if (existing != null) {
            return existing.orElse(null);
        }

        CachedImage loaded = tryLoadPng(key);
        cache.put(key, Optional.ofNullable(loaded));
        return loaded;
    }

    private CachedImage tryLoadPng(String rawTarget) {
        String lower = rawTarget.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://") || !lower.endsWith(".png")) {
            return null;
        }

        byte[] bytes = readAssetBytes(rawTarget);
        if (bytes == null || bytes.length == 0) {
            return null;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) {
            return null;
        }

        try {
            NativeImage img = NativeImage.read(bytes);
            int w = img.getWidth();
            int h = img.getHeight();
            if (w <= 0 || h <= 0) {
                img.close();
                return null;
            }
            Identifier texId = Identifier.fromNamespaceAndPath(
                    InfoDocRepository.INFO_NAMESPACE,
                    "info_dynamic_" + (nextTextureIndex++)
            );
            DynamicTexture dynTex = new DynamicTexture(texId::toString, img);
            mc.getTextureManager().register(texId, dynTex);
            return new CachedImage(texId, w, h);
        } catch (Exception ignored) {
            return null;
        }
    }

    private byte[] readAssetBytes(String rawTarget) {
        String cleaned = rawTarget.replace('\\', '/').trim();
        while (cleaned.startsWith("./") || cleaned.startsWith("../")) {
            if (cleaned.startsWith("./")) {
                cleaned = cleaned.substring(2);
            } else {
                cleaned = cleaned.substring(3);
            }
        }
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }

        String namespace = InfoDocRepository.INFO_NAMESPACE;
        String assetPath = cleaned;
        int colon = cleaned.indexOf(':');
        if (colon > 0) {
            namespace = cleaned.substring(0, colon);
            assetPath = cleaned.substring(colon + 1);
        } else if (cleaned.startsWith("assets/")) {
            String rest = cleaned.substring("assets/".length());
            int slash = rest.indexOf('/');
            if (slash > 0) {
                namespace = rest.substring(0, slash);
                assetPath = rest.substring(slash + 1);
            }
        }

        // Try direct candidate paths: as-is, under info/, under docs_assets/
        String[] candidates = {
                assetPath,
                "info/" + assetPath,
                "docs_assets/" + assetPath
        };

        // 1. ModContainer paths (handles uppercase filenames cleanly)
        Optional<ModContainer> modOpt = FabricLoader.getInstance().getModContainer(InfoDocRepository.MOD_ID);
        if (modOpt.isPresent()) {
            for (Path root : modOpt.get().getRootPaths()) {
                for (String cand : candidates) {
                    Path p = root.resolve("assets").resolve(namespace).resolve(cand);
                    if (Files.isRegularFile(p)) {
                        try {
                            return Files.readAllBytes(p);
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        }

        // 2. ResourceManager (lowercase assets & resource pack overrides)
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getResourceManager() != null) {
            for (String cand : candidates) {
                try {
                    Identifier id = Identifier.tryBuild(namespace, cand.toLowerCase(Locale.ROOT));
                    if (id != null) {
                        Optional<Resource> res = mc.getResourceManager().getResource(id);
                        if (res.isPresent()) {
                            try (InputStream is = res.get().open()) {
                                return is.readAllBytes();
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        return null;
    }

    public void dispose() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getTextureManager() != null) {
            for (Optional<CachedImage> opt : cache.values()) {
                if (opt.isPresent()) {
                    try {
                        mc.getTextureManager().release(opt.get().textureId());
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        cache.clear();
    }
}
