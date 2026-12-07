package com.Plumbiller.publicaddon.core.systems;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.util.FileManager;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ConfigStorage {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final AtomicBoolean DIRTY = new AtomicBoolean(false);
    private static volatile boolean loading = false;
    private static long lastSaveMs = 0L;

    private ConfigStorage() {
    }

    private static Path getConfigFile() {
        return FileManager.getAddonFolder().resolve("config.json");
    }

    public static void markDirty() {
        if (!loading) {
            DIRTY.set(true);
        }
    }

    public static void tickSave() {
        if (!DIRTY.get())
            return;
        long now = System.currentTimeMillis();
        if (now - lastSaveMs < 1500L)
            return;
        saveNow();
    }

    public static synchronized void saveNow() {
        if (loading)
            return;
        DIRTY.set(false);
        lastSaveMs = System.currentTimeMillis();
        try {
            Path file = getConfigFile();
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            JsonObject root = new JsonObject();
            JsonObject modulesObj = new JsonObject();
            for (Module m : Modules.get().getAll()) {
                JsonObject mo = new JsonObject();
                mo.addProperty("active", m.isActive());
                if (m.keybind.isSet()) {
                    JsonObject kb = new JsonObject();
                    kb.addProperty("isKey", m.keybind.isKey());
                    kb.addProperty("value", m.keybind.getValue());
                    kb.addProperty("modifiers", m.keybind.getModifiers());
                    mo.add("keybind", kb);
                }
                mo.add("settings", m.settings.toJson());
                modulesObj.add(m.name, mo);
            }
            root.add("modules", modulesObj);
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Main.LOG.error("Failed to save PlumbillerPublic config.json", e);
        }
    }

    public static synchronized void load() {
        loading = true;
        try {
            Path file = getConfigFile();
            if (!Files.exists(file))
                return;
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject())
                return;
            JsonObject root = parsed.getAsJsonObject();
            JsonObject modulesObj = root.has("modules") && root.get("modules").isJsonObject()
                    ? root.getAsJsonObject("modules")
                    : null;
            if (modulesObj == null)
                return;

            for (Module m : Modules.get().getAll()) {
                if (!modulesObj.has(m.name) || !modulesObj.get(m.name).isJsonObject())
                    continue;
                JsonObject mo = modulesObj.getAsJsonObject(m.name);
                if (mo.has("settings") && mo.get("settings").isJsonObject()) {
                    m.settings.fromJson(mo.getAsJsonObject("settings"));
                }
                if (mo.has("keybind") && mo.get("keybind").isJsonObject()) {
                    JsonObject kb = mo.getAsJsonObject("keybind");
                    boolean isKey = !kb.has("isKey") || kb.get("isKey").getAsBoolean();
                    int val = kb.has("value") ? kb.get("value").getAsInt() : -1;
                    int mods = kb.has("modifiers") ? kb.get("modifiers").getAsInt() : 0;
                    m.keybind.set(isKey, val, mods);
                }
                if (mo.has("active") && mo.get("active").getAsBoolean()) {
                    m.setActiveSilent(true);
                }
            }
        } catch (Exception e) {
            Main.LOG.error("Failed to load PlumbillerPublic config.json", e);
        } finally {
            loading = false;
            DIRTY.set(false);
        }
    }
}
