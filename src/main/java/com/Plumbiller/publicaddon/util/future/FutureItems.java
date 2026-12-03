package com.Plumbiller.publicaddon.util.future;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.compat.FutureItemsCompat;
import com.Plumbiller.publicaddon.util.future.FutureModelData.QuadData;
import com.Plumbiller.publicaddon.util.future.FutureModelData.TransformData;
import com.Plumbiller.publicaddon.util.future.FutureModelData.TransformSet;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Diff-only JSON model baker and GPU texture uploader for future Minecraft items/blocks.
 *
 * <p>Always checks the running client's {@link net.minecraft.server.packs.resources.ResourceManager}
 * before downloading any parent model or texture over HTTP, ensuring zero redundant downloads
 * for assets that already exist locally.
 */
public final class FutureItems {
    private static final String ASSETS_PRIMARY_FMT = "https://raw.githubusercontent.com/InventivetalentDev/minecraft-assets/%s/assets/minecraft/%s";
    private static final String ASSETS_FALLBACK_FMT = "https://raw.githubusercontent.com/misode/mcmeta/%s-assets/assets/minecraft/%s";

    private static final Map<String, BakedFutureItem> BAKED_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> LOADING_IDS = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED_IDS = ConcurrentHashMap.newKeySet();
    private static final Set<String> MISSING_REL_PATHS = ConcurrentHashMap.newKeySet();
    private static final Map<Identifier, UploadedTexture> UPLOADED_TEXTURES = new ConcurrentHashMap<>();

    private static final AtomicBoolean PRELOAD_STARTED = new AtomicBoolean(false);

    private FutureItems() {
    }

    public static void clearRuntimeCache() {
        BAKED_CACHE.clear();
        LOADING_IDS.clear();
        FAILED_IDS.clear();
        MISSING_REL_PATHS.clear();
    }

    public static void startDiffPreload() {
        if (!PRELOAD_STARTED.compareAndSet(false, true) || FutureItemRegistry.isUpToDate()) {
            return;
        }
        Thread t = new Thread(() -> {
            Set<String> diff = FutureItemRegistry.getDiffItemIds();
            if (diff.isEmpty() || FutureItemRegistry.isUpToDate()) {
                return;
            }
            Main.LOG.info("[FutureItems] Preloading {} diff item definition(s) for {}...",
                    diff.size(), FutureItemRegistry.getTargetVersion());
            int loaded = 0;
            for (String id : diff) {
                if (FutureItemRegistry.isUpToDate()) {
                    return;
                }
                if (loadAndBakeSync(id) != null) {
                    loaded++;
                }
            }
            Main.LOG.info("[FutureItems] Diff preload complete ({}/{} models baked).", loaded, diff.size());
        }, "Plumbiller-FutureItems-Preload");
        t.setDaemon(true);
        t.start();
    }

    public static boolean populateRenderState(
            String cleanId,
            ItemStackRenderState state,
            ItemStack stack,
            ItemDisplayContext displayContext) {
        if (cleanId == null || state == null || !FutureItemRegistry.isReady() || FutureItemRegistry.isUpToDate()) {
            return false;
        }
        String normalized = FutureItemRegistry.cleanItemId(cleanId);
        if (!FutureItemRegistry.isDiffFutureItem(normalized)) {
            return false;
        }

        BakedFutureItem baked = BAKED_CACHE.get(normalized);
        if (baked == null) {
            if (!FAILED_IDS.contains(normalized) && LOADING_IDS.add(normalized)) {
                Thread worker = new Thread(() -> {
                    try {
                        loadAndBakeSync(normalized);
                    } finally {
                        LOADING_IDS.remove(normalized);
                    }
                }, "Plumbiller-FutureItem-" + normalized);
                worker.setDaemon(true);
                worker.start();
            }
            return false;
        }

        if (baked.layers.isEmpty()) {
            return false;
        }

        state.ensureCapacity(baked.layers.size());
        state.appendModelIdentityElement("plumbiller_future:" + FutureItemRegistry.getTargetVersion() + ":" + normalized);

        TransformData transform = baked.transforms.getForContext(displayContext);
        boolean hasFoil = stack != null && stack.hasFoil();
        boolean appliedAny = false;

        for (BakedLayer layer : baked.layers) {
            UploadedTexture tex = ensureUploaded(layer.texId, layer.textureRelPath);
            if (tex == null) {
                continue;
            }
            List<QuadData> layerQuads = layer.quads;
            if (layer.isFlatSprite && tex.extrudedQuads != null && !tex.extrudedQuads.isEmpty()) {
                layerQuads = tex.extrudedQuads;
            }
            if (layerQuads == null || layerQuads.isEmpty()) {
                continue;
            }
            FutureItemsCompat.applyLayer(
                    state,
                    layerQuads,
                    layer.texId,
                    tex.sprite,
                    baked.usesBlockLight,
                    transform,
                    hasFoil);
            appliedAny = true;
        }
        return appliedAny;
    }

    private static BakedFutureItem loadAndBakeSync(String cleanId) {
        BakedFutureItem existing = BAKED_CACHE.get(cleanId);
        if (existing != null) {
            return existing;
        }
        try {
            JsonObject itemDef = loadJsonAsset("items/" + cleanId + ".json");
            List<String> modelRefs = new ArrayList<>();
            if (itemDef != null && itemDef.has("model") && itemDef.get("model").isJsonObject()) {
                collectModelRefs(itemDef.getAsJsonObject("model"), modelRefs);
            }
            if (modelRefs.isEmpty()) {
                modelRefs.add("item/" + cleanId);
            }

            Map<Identifier, BakedLayerBuilder> groupedLayers = new LinkedHashMap<>();
            TransformSet resolvedTransforms = null;
            boolean usesBlockLight = true;

            for (String modelRef : modelRefs) {
                ResolvedModel model = resolveModelChain(modelRef, 0);
                if (model == null) {
                    continue;
                }
                if (resolvedTransforms == null) {
                    resolvedTransforms = model.transforms;
                    usesBlockLight = !"front".equalsIgnoreCase(model.guiLight);
                }
                bakeResolvedModel(model, groupedLayers);
            }

            if (groupedLayers.isEmpty()) {
                // Direct fallback: try textures/item/<cleanId>.png or textures/block/<cleanId>.png
                String directTex = resolveExistingOrRemoteTexture("item/" + cleanId);
                if (directTex == null) {
                    directTex = resolveExistingOrRemoteTexture("block/" + cleanId);
                }
                if (directTex != null) {
                    Identifier texId = toDynamicTexId(directTex);
                    BakedLayerBuilder builder = new BakedLayerBuilder(texId, directTex, true);
                    builder.quads.addAll(buildFlatItemFallbackQuads(texId, -1));
                    groupedLayers.put(texId, builder);
                    resolvedTransforms = TransformSet.DEFAULT_ITEM;
                    usesBlockLight = false;
                }
            }

            if (groupedLayers.isEmpty()) {
                FAILED_IDS.add(cleanId);
                return null;
            }

            List<BakedLayer> layers = new ArrayList<>(groupedLayers.size());
            for (BakedLayerBuilder b : groupedLayers.values()) {
                layers.add(new BakedLayer(b.texId, b.textureRelPath, List.copyOf(b.quads), b.isFlatSprite));
            }
            BakedFutureItem baked = new BakedFutureItem(
                    layers,
                    resolvedTransforms != null ? resolvedTransforms : TransformSet.DEFAULT_ITEM,
                    usesBlockLight);
            BAKED_CACHE.put(cleanId, baked);
            return baked;
        } catch (Exception e) {
            FAILED_IDS.add(cleanId);
            return null;
        }
    }

    private static void collectModelRefs(JsonObject modelNode, List<String> out) {
        if (modelNode == null) {
            return;
        }
        String type = modelNode.has("type") ? modelNode.get("type").getAsString() : "";
        if (type.endsWith("model") && modelNode.has("model")) {
            out.add(modelNode.get("model").getAsString());
            return;
        }
        if (type.endsWith("composite") && modelNode.has("models") && modelNode.get("models").isJsonArray()) {
            for (JsonElement el : modelNode.getAsJsonArray("models")) {
                if (el.isJsonObject()) {
                    collectModelRefs(el.getAsJsonObject(), out);
                }
            }
            return;
        }
        if (type.endsWith("condition")) {
            if (modelNode.has("on_false") && modelNode.get("on_false").isJsonObject()) {
                collectModelRefs(modelNode.getAsJsonObject("on_false"), out);
            } else if (modelNode.has("on_true") && modelNode.get("on_true").isJsonObject()) {
                collectModelRefs(modelNode.getAsJsonObject("on_true"), out);
            }
            return;
        }
        if (type.endsWith("select") || type.endsWith("range_dispatch")) {
            if (modelNode.has("fallback") && modelNode.get("fallback").isJsonObject()) {
                collectModelRefs(modelNode.getAsJsonObject("fallback"), out);
            } else if (modelNode.has("cases") && modelNode.get("cases").isJsonArray()) {
                JsonArray arr = modelNode.getAsJsonArray("cases");
                if (!arr.isEmpty() && arr.get(0).isJsonObject()) {
                    JsonObject first = arr.get(0).getAsJsonObject();
                    if (first.has("model") && first.get("model").isJsonObject()) {
                        collectModelRefs(first.getAsJsonObject("model"), out);
                    }
                }
            } else if (modelNode.has("entries") && modelNode.get("entries").isJsonArray()) {
                JsonArray arr = modelNode.getAsJsonArray("entries");
                if (!arr.isEmpty() && arr.get(0).isJsonObject()) {
                    JsonObject first = arr.get(0).getAsJsonObject();
                    if (first.has("model") && first.get("model").isJsonObject()) {
                        collectModelRefs(first.getAsJsonObject("model"), out);
                    }
                }
            }
            return;
        }
        if (type.endsWith("special") && modelNode.has("base")) {
            out.add(modelNode.get("base").getAsString());
            return;
        }
        if (modelNode.has("model") && modelNode.get("model").isJsonPrimitive()) {
            out.add(modelNode.get("model").getAsString());
        }
    }

    private static ResolvedModel resolveModelChain(String modelRef, int depth) {
        if (modelRef == null || depth > 12) {
            return null;
        }
        String relModel = stripNamespace(modelRef);
        if (relModel.equals("builtin/generated") || relModel.equals("builtin/entity")) {
            return new ResolvedModel(true, "front", new HashMap<>(), null, TransformSet.DEFAULT_ITEM);
        }

        JsonObject obj = loadJsonAsset("models/" + relModel + ".json");
        if (obj == null) {
            return null;
        }

        ResolvedModel parent = null;
        if (obj.has("parent") && obj.get("parent").isJsonPrimitive()) {
            parent = resolveModelChain(obj.get("parent").getAsString(), depth + 1);
        }

        boolean isGenerated = parent != null && parent.isGenerated;
        if (obj.has("parent") && "minecraft:item/generated".equals(obj.get("parent").getAsString())) {
            isGenerated = true;
        }

        String guiLight = obj.has("gui_light") ? obj.get("gui_light").getAsString()
                : (parent != null ? parent.guiLight : "side");

        Map<String, String> textures = new LinkedHashMap<>();
        if (parent != null) {
            textures.putAll(parent.textures);
        }
        if (obj.has("textures") && obj.get("textures").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : obj.getAsJsonObject("textures").entrySet()) {
                if (e.getValue().isJsonPrimitive()) {
                    textures.put(e.getKey(), e.getValue().getAsString());
                }
            }
        }

        JsonArray elements = obj.has("elements") && obj.get("elements").isJsonArray()
                ? obj.getAsJsonArray("elements")
                : (parent != null ? parent.elements : null);

        TransformSet baseTransforms = parent != null ? parent.transforms
                : (relModel.startsWith("block/") ? TransformSet.DEFAULT_BLOCK : TransformSet.DEFAULT_ITEM);
        TransformSet transforms = obj.has("display") && obj.get("display").isJsonObject()
                ? parseDisplayTransforms(obj.getAsJsonObject("display"), baseTransforms)
                : baseTransforms;

        if (elements == null && !textures.isEmpty() && relModel.startsWith("item/")) {
            isGenerated = true;
        }

        return new ResolvedModel(isGenerated, guiLight, textures, elements, transforms);
    }

    private static void bakeResolvedModel(ResolvedModel model, Map<Identifier, BakedLayerBuilder> groupedLayers) {
        if (model.elements != null && !model.elements.isEmpty()) {
            for (JsonElement el : model.elements) {
                if (!el.isJsonObject()) {
                    continue;
                }
                bakeElement(el.getAsJsonObject(), model.textures, groupedLayers);
            }
            return;
        }

        // Generated 2D item layers (layer0, layer1, ...)
        for (int idx = 0; idx < 5; idx++) {
            String ref = resolveTextureVar("#layer" + idx, model.textures);
            if (ref == null) {
                continue;
            }
            String texPath = ensureTextureAvailable(ref);
            if (texPath == null) {
                continue;
            }
            Identifier texId = toDynamicTexId(texPath);
            BakedLayerBuilder builder = groupedLayers.computeIfAbsent(texId, k -> new BakedLayerBuilder(k, texPath, true));
            builder.quads.addAll(buildFlatItemFallbackQuads(texId, -1));
        }
    }

    private static void bakeElement(
            JsonObject elem,
            Map<String, String> textures,
            Map<Identifier, BakedLayerBuilder> groupedLayers) {
        if (!elem.has("from") || !elem.has("to") || !elem.has("faces")) {
            return;
        }
        float[] from = readVec3(elem.getAsJsonArray("from"));
        float[] to = readVec3(elem.getAsJsonArray("to"));
        boolean shade = !elem.has("shade") || elem.get("shade").getAsBoolean();

        RotationSpec rot = elem.has("rotation") && elem.get("rotation").isJsonObject()
                ? parseRotation(elem.getAsJsonObject("rotation"))
                : null;

        float x1 = from[0] / 16f, y1 = from[1] / 16f, z1 = from[2] / 16f;
        float x2 = to[0] / 16f, y2 = to[1] / 16f, z2 = to[2] / 16f;

        JsonObject faces = elem.getAsJsonObject("faces");
        for (Map.Entry<String, JsonElement> entry : faces.entrySet()) {
            Direction dir = Direction.byName(entry.getKey().toLowerCase(Locale.ROOT));
            if (dir == null || !entry.getValue().isJsonObject()) {
                continue;
            }
            JsonObject face = entry.getValue().getAsJsonObject();
            String texVar = face.has("texture") ? face.get("texture").getAsString() : null;
            String resolvedTex = resolveTextureVar(texVar, textures);
            if (resolvedTex == null) {
                continue;
            }
            String texPath = ensureTextureAvailable(resolvedTex);
            if (texPath == null) {
                continue;
            }
            Identifier texId = toDynamicTexId(texPath);
            int tintIndex = face.has("tintindex") ? face.get("tintindex").getAsInt() : -1;
            int uvRot = face.has("rotation") ? face.get("rotation").getAsInt() : 0;

            float[] uv = face.has("uv") && face.get("uv").isJsonArray()
                    ? readVec4(face.getAsJsonArray("uv"))
                    : defaultUvForFace(dir, from, to);

            float uMin = uv[0] / 16f;
            float vMin = uv[1] / 16f;
            float uMax = uv[2] / 16f;
            float vMax = uv[3] / 16f;

            Vector3f[] pos = cornersForFace(dir, x1, y1, z1, x2, y2, z2);
            if (rot != null) {
                for (Vector3f p : pos) {
                    applyElementRotation(p, rot);
                }
            }
            float[][] uvCorners = rotateUvCorners(uMin, vMin, uMax, vMax, uvRot);

            BakedLayerBuilder builder = groupedLayers.computeIfAbsent(texId, k -> new BakedLayerBuilder(k, texPath, false));
            builder.quads.add(new QuadData(
                    pos[0], pos[1], pos[2], pos[3],
                    uvCorners[0][0], uvCorners[0][1],
                    uvCorners[1][0], uvCorners[1][1],
                    uvCorners[2][0], uvCorners[2][1],
                    uvCorners[3][0], uvCorners[3][1],
                    dir, shade, tintIndex, texId));
        }
    }

    private static List<QuadData> buildFlatItemFallbackQuads(Identifier texId, int tintIndex) {
        List<QuadData> quads = new ArrayList<>(2);
        float zFront = 8.5f / 16f;
        float zBack = 7.5f / 16f;
        // SOUTH (+Z front)
        quads.add(new QuadData(
                new Vector3f(0f, 1f, zFront),
                new Vector3f(0f, 0f, zFront),
                new Vector3f(1f, 0f, zFront),
                new Vector3f(1f, 1f, zFront),
                0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f,
                Direction.SOUTH, false, tintIndex, texId));
        // NORTH (-Z back)
        quads.add(new QuadData(
                new Vector3f(1f, 1f, zBack),
                new Vector3f(1f, 0f, zBack),
                new Vector3f(0f, 0f, zBack),
                new Vector3f(0f, 1f, zBack),
                1f, 0f, 1f, 1f, 0f, 1f, 0f, 0f,
                Direction.NORTH, false, tintIndex, texId));
        return quads;
    }

    private static List<QuadData> buildExtrudedSpriteQuads(Identifier texId, NativeImage image, int tintIndex) {
        int w = image.getWidth();
        int h = Math.min(image.getHeight(), w); // Handle vertical animation strips cleanly by taking frame 0
        List<QuadData> quads = new ArrayList<>();
        quads.addAll(buildFlatItemFallbackQuads(texId, tintIndex));

        float zFront = 8.5f / 16f;
        float zBack = 7.5f / 16f;

        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                if (isTransparent(image, px, py)) {
                    continue;
                }
                float x1 = (float) px / w;
                float x2 = (float) (px + 1) / w;
                float yTop = 1f - (float) py / h;
                float yBot = 1f - (float) (py + 1) / h;

                float u1 = (float) px / w;
                float u2 = (float) (px + 1) / w;
                float v1 = (float) py / image.getHeight();
                float v2 = (float) (py + 1) / image.getHeight();

                // Left edge (WEST)
                if (px == 0 || isTransparent(image, px - 1, py)) {
                    quads.add(new QuadData(
                            new Vector3f(x1, yTop, zBack), new Vector3f(x1, yBot, zBack),
                            new Vector3f(x1, yBot, zFront), new Vector3f(x1, yTop, zFront),
                            u1, v1, u1, v2, u2, v2, u2, v1,
                            Direction.WEST, false, tintIndex, texId));
                }
                // Right edge (EAST)
                if (px == w - 1 || isTransparent(image, px + 1, py)) {
                    quads.add(new QuadData(
                            new Vector3f(x2, yTop, zFront), new Vector3f(x2, yBot, zFront),
                            new Vector3f(x2, yBot, zBack), new Vector3f(x2, yTop, zBack),
                            u1, v1, u1, v2, u2, v2, u2, v1,
                            Direction.EAST, false, tintIndex, texId));
                }
                // Top edge (UP)
                if (py == 0 || isTransparent(image, px, py - 1)) {
                    quads.add(new QuadData(
                            new Vector3f(x1, yTop, zBack), new Vector3f(x1, yTop, zFront),
                            new Vector3f(x2, yTop, zFront), new Vector3f(x2, yTop, zBack),
                            u1, v1, u1, v2, u2, v2, u2, v1,
                            Direction.UP, false, tintIndex, texId));
                }
                // Bottom edge (DOWN)
                if (py == h - 1 || isTransparent(image, px, py + 1)) {
                    quads.add(new QuadData(
                            new Vector3f(x1, yBot, zFront), new Vector3f(x1, yBot, zBack),
                            new Vector3f(x2, yBot, zBack), new Vector3f(x2, yBot, zFront),
                            u1, v1, u1, v2, u2, v2, u2, v1,
                            Direction.DOWN, false, tintIndex, texId));
                }
            }
        }
        return quads;
    }

    private static boolean isTransparent(NativeImage img, int x, int y) {
        int argb = img.getPixel(x, y);
        return ((argb >>> 24) & 0xFF) < 16;
    }

    private static UploadedTexture ensureUploaded(Identifier texId, String textureRelPath) {
        UploadedTexture existing = UPLOADED_TEXTURES.get(texId);
        if (existing != null) {
            return existing;
        }
        byte[] png = loadBinaryAsset("textures/" + textureRelPath + ".png");
        if (png == null) {
            return null;
        }
        try {
            NativeImage raw = NativeImage.read(png);
            int w = raw.getWidth();
            int h = raw.getHeight();
            NativeImage uploadImg;
            if (h > w && w > 0 && h % w == 0) {
                // Animated sprite sheet: copy first square frame so UVs [0..1] display frame 0 cleanly
                uploadImg = new NativeImage(w, w, false);
                for (int y = 0; y < w; y++) {
                    for (int x = 0; x < w; x++) {
                        uploadImg.setPixel(x, y, raw.getPixel(x, y));
                    }
                }
                raw.close();
            } else {
                uploadImg = raw;
            }
            List<QuadData> extruded = buildExtrudedSpriteQuads(texId, uploadImg, -1);
            int fw = uploadImg.getWidth();
            int fh = uploadImg.getHeight();

            DynamicTexture dynTex = new DynamicTexture(() -> texId.toString(), uploadImg);
            Minecraft.getInstance().getTextureManager().register(texId, dynTex);
            Object sprite = FutureItemsCompat.createSprite(texId, fw, fh);
            UploadedTexture uploaded = new UploadedTexture(sprite, List.copyOf(extruded));
            UPLOADED_TEXTURES.put(texId, uploaded);
            return uploaded;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Local-first JSON loader:
     * 1. Disk cache under PlumbillerAddon/FutureItems/<target>/assets/minecraft/<relPath>
     * 2. Local client ResourceManager (vanilla JAR + packs -> ZERO network download if client already has it)
     * 3. Remote fetch from InventivetalentDev/minecraft-assets or misode/mcmeta (only when missing locally)
     */
    private static JsonObject loadJsonAsset(String relPath) {
        String text = loadTextAsset(relPath);
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return JsonParser.parseString(text).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static String loadTextAsset(String relPath) {
        byte[] bytes = loadBinaryAsset(relPath);
        return bytes != null ? new String(bytes, StandardCharsets.UTF_8) : null;
    }

    private static byte[] loadBinaryAsset(String relPath) {
        if (relPath == null || relPath.isEmpty() || MISSING_REL_PATHS.contains(relPath)) {
            return null;
        }

        // 1. Check disk cache
        Path cacheRoot = FutureItemRegistry.getTargetCacheDir();
        Path cachedFile = cacheRoot != null ? cacheRoot.resolve("assets/minecraft/" + relPath) : null;
        if (cachedFile != null && Files.isRegularFile(cachedFile)) {
            try {
                return Files.readAllBytes(cachedFile);
            } catch (Exception ignored) {
            }
        }

        // 2. Check running client ResourceManager FIRST (never re-download vanilla/local assets)
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getResourceManager() != null) {
                Identifier id = Identifier.withDefaultNamespace(relPath);
                Optional<Resource> res = mc.getResourceManager().getResource(id);
                if (res.isPresent()) {
                    try (InputStream is = res.get().open()) {
                        return is.readAllBytes();
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // 3. Download missing asset from target version repo
        String target = FutureItemRegistry.getTargetVersion();
        if (target == null || target.isEmpty() || FutureItemRegistry.isUpToDate()) {
            return null;
        }
        byte[] downloaded = FutureItemRegistry.httpGetBytes(String.format(Locale.ROOT, ASSETS_PRIMARY_FMT, target, relPath));
        if (downloaded == null) {
            downloaded = FutureItemRegistry.httpGetBytes(String.format(Locale.ROOT, ASSETS_FALLBACK_FMT, target, relPath));
        }
        if (downloaded != null) {
            if (cachedFile != null) {
                try {
                    if (cachedFile.getParent() != null) {
                        Files.createDirectories(cachedFile.getParent());
                    }
                    Files.write(cachedFile, downloaded);
                } catch (Exception ignored) {
                }
            }
            return downloaded;
        }

        MISSING_REL_PATHS.add(relPath);
        return null;
    }

    private static String ensureTextureAvailable(String texRef) {
        if (texRef == null || texRef.isEmpty()) {
            return null;
        }
        String rel = stripNamespace(texRef);
        return loadBinaryAsset("textures/" + rel + ".png") != null ? rel : null;
    }

    private static String resolveExistingOrRemoteTexture(String rel) {
        return loadBinaryAsset("textures/" + rel + ".png") != null ? rel : null;
    }

    private static String resolveTextureVar(String ref, Map<String, String> textures) {
        String cur = ref;
        for (int i = 0; i < 10 && cur != null; i++) {
            if (cur.startsWith("#")) {
                cur = textures.get(cur.substring(1));
            } else {
                return cur;
            }
        }
        return null;
    }

    private static String stripNamespace(String ref) {
        String s = ref.trim().toLowerCase(Locale.ROOT);
        int colon = s.indexOf(':');
        return colon >= 0 ? s.substring(colon + 1) : s;
    }

    private static Identifier toDynamicTexId(String relTexPath) {
        String safe = relTexPath.replaceAll("[^a-z0-9/_\\-.]", "_");
        return Identifier.fromNamespaceAndPath("plumbiller", "future_tex/" + safe);
    }

    private static Vector3f[] cornersForFace(Direction dir, float x1, float y1, float z1, float x2, float y2, float z2) {
        return switch (dir) {
            case UP -> new Vector3f[] {
                    new Vector3f(x1, y2, z1), new Vector3f(x1, y2, z2),
                    new Vector3f(x2, y2, z2), new Vector3f(x2, y2, z1)
            };
            case DOWN -> new Vector3f[] {
                    new Vector3f(x1, y1, z2), new Vector3f(x1, y1, z1),
                    new Vector3f(x2, y1, z1), new Vector3f(x2, y1, z2)
            };
            case NORTH -> new Vector3f[] {
                    new Vector3f(x2, y2, z1), new Vector3f(x2, y1, z1),
                    new Vector3f(x1, y1, z1), new Vector3f(x1, y2, z1)
            };
            case SOUTH -> new Vector3f[] {
                    new Vector3f(x1, y2, z2), new Vector3f(x1, y1, z2),
                    new Vector3f(x2, y1, z2), new Vector3f(x2, y2, z2)
            };
            case WEST -> new Vector3f[] {
                    new Vector3f(x1, y2, z1), new Vector3f(x1, y1, z1),
                    new Vector3f(x1, y1, z2), new Vector3f(x1, y2, z2)
            };
            case EAST -> new Vector3f[] {
                    new Vector3f(x2, y2, z2), new Vector3f(x2, y1, z2),
                    new Vector3f(x2, y1, z1), new Vector3f(x2, y2, z1)
            };
        };
    }

    private static float[] defaultUvForFace(Direction dir, float[] f, float[] t) {
        return switch (dir) {
            case UP, DOWN -> new float[] { f[0], f[2], t[0], t[2] };
            case NORTH, SOUTH -> new float[] { f[0], 16f - t[1], t[0], 16f - f[1] };
            case WEST, EAST -> new float[] { f[2], 16f - t[1], t[2], 16f - f[1] };
        };
    }

    private static float[][] rotateUvCorners(float uMin, float vMin, float uMax, float vMax, int rotDeg) {
        float[][] corners = new float[][] {
                { uMin, vMin },
                { uMin, vMax },
                { uMax, vMax },
                { uMax, vMin }
        };
        int shift = Math.floorMod(rotDeg / 90, 4);
        if (shift == 0) {
            return corners;
        }
        float[][] out = new float[4][];
        for (int i = 0; i < 4; i++) {
            out[i] = corners[(i - shift + 4) % 4];
        }
        return out;
    }

    private static void applyElementRotation(Vector3f p, RotationSpec rot) {
        p.sub(rot.ox, rot.oy, rot.oz);
        Matrix3f mat = new Matrix3f();
        float rad = (float) Math.toRadians(rot.angle);
        switch (rot.axis) {
            case "x" -> mat.rotateX(rad);
            case "y" -> mat.rotateY(rad);
            case "z" -> mat.rotateZ(rad);
        }
        if (rot.rescale) {
            float scale = 1f / (float) Math.cos(Math.abs(rad));
            switch (rot.axis) {
                case "x" -> mat.scale(1f, scale, scale);
                case "y" -> mat.scale(scale, 1f, scale);
                case "z" -> mat.scale(scale, scale, 1f);
            }
        }
        mat.transform(p);
        p.add(rot.ox, rot.oy, rot.oz);
    }

    private static RotationSpec parseRotation(JsonObject obj) {
        float[] origin = obj.has("origin") ? readVec3(obj.getAsJsonArray("origin")) : new float[] { 8f, 8f, 8f };
        String axis = obj.has("axis") ? obj.get("axis").getAsString().toLowerCase(Locale.ROOT) : "y";
        float angle = obj.has("angle") ? obj.get("angle").getAsFloat() : 0f;
        boolean rescale = obj.has("rescale") && obj.get("rescale").getAsBoolean();
        return new RotationSpec(origin[0] / 16f, origin[1] / 16f, origin[2] / 16f, axis, angle, rescale);
    }

    private static TransformSet parseDisplayTransforms(JsonObject display, TransformSet fallback) {
        return new TransformSet(
                parseTransform(display, "thirdperson_lefthand", fallback.thirdPersonLeft()),
                parseTransform(display, "thirdperson_righthand", fallback.thirdPersonRight()),
                parseTransform(display, "firstperson_lefthand", fallback.firstPersonLeft()),
                parseTransform(display, "firstperson_righthand", fallback.firstPersonRight()),
                parseTransform(display, "head", fallback.head()),
                parseTransform(display, "gui", fallback.gui()),
                parseTransform(display, "ground", fallback.ground()),
                parseTransform(display, "fixed", fallback.fixed()),
                fallback.fixedFromBottom());
    }

    private static TransformData parseTransform(JsonObject display, String key, TransformData fallback) {
        if (!display.has(key) || !display.get(key).isJsonObject()) {
            return fallback;
        }
        JsonObject t = display.getAsJsonObject(key);
        float[] rot = t.has("rotation") ? readVec3(t.getAsJsonArray("rotation")) : new float[] { 0, 0, 0 };
        float[] tr = t.has("translation") ? readVec3(t.getAsJsonArray("translation")) : new float[] { 0, 0, 0 };
        float[] sc = t.has("scale") ? readVec3(t.getAsJsonArray("scale")) : new float[] { 1, 1, 1 };
        return new TransformData(
                rot[0], rot[1], rot[2],
                tr[0] / 16f, tr[1] / 16f, tr[2] / 16f,
                sc[0], sc[1], sc[2]);
    }

    private static float[] readVec3(JsonArray arr) {
        return new float[] { arr.get(0).getAsFloat(), arr.get(1).getAsFloat(), arr.get(2).getAsFloat() };
    }

    private static float[] readVec4(JsonArray arr) {
        return new float[] { arr.get(0).getAsFloat(), arr.get(1).getAsFloat(), arr.get(2).getAsFloat(), arr.get(3).getAsFloat() };
    }

    private record RotationSpec(float ox, float oy, float oz, String axis, float angle, boolean rescale) {
    }

    private record ResolvedModel(
            boolean isGenerated,
            String guiLight,
            Map<String, String> textures,
            JsonArray elements,
            TransformSet transforms) {
    }

    private static final class BakedLayerBuilder {
        final Identifier texId;
        final String textureRelPath;
        final boolean isFlatSprite;
        final List<QuadData> quads = new ArrayList<>();

        BakedLayerBuilder(Identifier texId, String textureRelPath, boolean isFlatSprite) {
            this.texId = texId;
            this.textureRelPath = textureRelPath;
            this.isFlatSprite = isFlatSprite;
        }
    }

    private record BakedLayer(Identifier texId, String textureRelPath, List<QuadData> quads, boolean isFlatSprite) {
    }

    private record BakedFutureItem(List<BakedLayer> layers, TransformSet transforms, boolean usesBlockLight) {
    }

    private record UploadedTexture(Object sprite, List<QuadData> extrudedQuads) {
    }
}
