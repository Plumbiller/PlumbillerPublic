package com.Plumbiller.publicaddon.util;

import com.mojang.authlib.GameProfile;
import meteordevelopment.meteorclient.events.meteor.KeyEvent;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Function;

/**
 * Runtime-safe compatibility helpers across Minecraft 1.21.4 through 1.21.11 (dev Yarn & production intermediary).
 */
public class MultiVersionCompat {

    private static Method gameProfileNameMethod;
    private static Method gameProfileIdMethod;
    private static Method entityWorldMethod;

    private static Field selectedSlotField;
    private static Method getSelectedSlotMethod;
    private static Method setSelectedSlotMethod;
    private static Field mainStacksField;
    private static Method getMainStacksMethod;

    private static Method drawTexturedQuadMethod;
    private static Method drawTextureLayerMethod;
    private static Method getGuiTexturedLayerMethod;
    private static Method matrixPushMethod;
    private static Method matrixPopMethod;
    private static Method matrixTranslate3fMethod;
    private static boolean textureLookupDone = false;

    private static Field keyEventKeyField;
    private static Method keyEventKeyMethod;
    private static Field keyEventModsField;
    private static Method keyEventModsMethod;

    private static MappingResolver resolver() {
        return FabricLoader.getInstance().getMappingResolver();
    }

    public static String getProfileName(GameProfile profile) {
        if (profile == null)
            return null;
        try {
            if (gameProfileNameMethod == null) {
                gameProfileNameMethod = findMethod(GameProfile.class, String.class, "getName", "name");
            }
            return (String) gameProfileNameMethod.invoke(profile);
        } catch (Exception e) {
            throw new RuntimeException("Failed to get GameProfile name", e);
        }
    }

    public static UUID getProfileId(GameProfile profile) {
        if (profile == null)
            return null;
        try {
            if (gameProfileIdMethod == null) {
                gameProfileIdMethod = findMethod(GameProfile.class, UUID.class, "getId", "id");
            }
            return (UUID) gameProfileIdMethod.invoke(profile);
        } catch (Exception e) {
            throw new RuntimeException("Failed to get GameProfile ID", e);
        }
    }

    public static World getEntityWorld(Entity entity) {
        if (entity == null)
            return null;
        try {
            if (entityWorldMethod == null) {
                String mapped = resolver().mapMethodName("intermediary", "net.minecraft.class_1297", "method_37908",
                        "()Lnet/minecraft/class_1937;");
                entityWorldMethod = findMethod(Entity.class, World.class, mapped, "getWorld", "getEntityWorld");
            }
            return (World) entityWorldMethod.invoke(entity);
        } catch (Exception e) {
            throw new RuntimeException("Failed to get Entity World", e);
        }
    }

    public static String getWorldDimensionId(World world) {
        if (world == null)
            return "minecraft:overworld";
        return world.getRegistryKey().getValue().toString();
    }

    public static int getSelectedSlot(PlayerInventory inv) {
        if (inv == null)
            return 0;
        try {
            if (getSelectedSlotMethod == null && selectedSlotField == null) {
                String mappedMethod = resolver().mapMethodName("intermediary", "net.minecraft.class_1661",
                        "method_67532", "()I");
                try {
                    getSelectedSlotMethod = PlayerInventory.class.getMethod(mappedMethod);
                } catch (NoSuchMethodException e) {
                    String mappedField = resolver().mapFieldName("intermediary", "net.minecraft.class_1661",
                            "field_7545", "I");
                    selectedSlotField = PlayerInventory.class.getDeclaredField(mappedField);
                    selectedSlotField.setAccessible(true);
                }
            }
            if (getSelectedSlotMethod != null) {
                return (int) getSelectedSlotMethod.invoke(inv);
            }
            return selectedSlotField.getInt(inv);
        } catch (Exception e) {
            throw new RuntimeException("Failed to get selected slot", e);
        }
    }

    public static void setSelectedSlot(PlayerInventory inv, int slot) {
        if (inv == null)
            return;
        try {
            if (setSelectedSlotMethod == null && selectedSlotField == null) {
                String mappedMethod = resolver().mapMethodName("intermediary", "net.minecraft.class_1661",
                        "method_61496", "(I)V");
                try {
                    setSelectedSlotMethod = PlayerInventory.class.getMethod(mappedMethod, int.class);
                } catch (NoSuchMethodException e) {
                    String mappedField = resolver().mapFieldName("intermediary", "net.minecraft.class_1661",
                            "field_7545", "I");
                    selectedSlotField = PlayerInventory.class.getDeclaredField(mappedField);
                    selectedSlotField.setAccessible(true);
                }
            }
            if (setSelectedSlotMethod != null) {
                setSelectedSlotMethod.invoke(inv, slot);
            } else {
                selectedSlotField.setInt(inv, slot);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to set selected slot", e);
        }
    }

    @SuppressWarnings("unchecked")
    public static DefaultedList<ItemStack> getMainStacks(PlayerInventory inv) {
        if (inv == null)
            return null;
        try {
            if (getMainStacksMethod == null && mainStacksField == null) {
                String mappedMethod = resolver().mapMethodName("intermediary", "net.minecraft.class_1661",
                        "method_67533", "()Lnet/minecraft/class_2371;");
                try {
                    getMainStacksMethod = PlayerInventory.class.getMethod(mappedMethod);
                } catch (NoSuchMethodException e) {
                    String mappedField = resolver().mapFieldName("intermediary", "net.minecraft.class_1661",
                            "field_7547", "Lnet/minecraft/class_2371;");
                    mainStacksField = PlayerInventory.class.getDeclaredField(mappedField);
                    mainStacksField.setAccessible(true);
                }
            }
            if (getMainStacksMethod != null) {
                return (DefaultedList<ItemStack>) getMainStacksMethod.invoke(inv);
            }
            return (DefaultedList<ItemStack>) mainStacksField.get(inv);
        } catch (Exception e) {
            throw new RuntimeException("Failed to get main inventory stacks", e);
        }
    }

    public static void drawText(DrawContext context, TextRenderer textRenderer, Text text, int x, int y, int color,
            boolean shadow) {
        context.drawText(textRenderer, text, x, y, color, shadow);
    }

    public static void drawTexture(DrawContext context, Identifier texture, int x, int y, int width, int height,
            boolean elevateZForOldMc) {
        try {
            initTextureMethods();
            if (drawTexturedQuadMethod != null) {
                // 1.21.6–1.21.11: DrawContext.drawTexturedQuad(Identifier, int x1, int y1, int x2, int y2, float u1, float u2, float v1, float v2)
                drawTexturedQuadMethod.invoke(context, texture, x, y, x + width, y + height, 0f, 1f, 0f, 1f);
            } else if (drawTextureLayerMethod != null && getGuiTexturedLayerMethod != null) {
                // 1.21.4–1.21.5: DrawContext.drawTexture(Function<Identifier, RenderLayer>, Identifier, int x, int y, float u, float v, int w, int h, int texW, int texH)
                Object matrices = context.getMatrices();
                boolean pushed = false;
                if (elevateZForOldMc && matrixPushMethod != null && matrixTranslate3fMethod != null
                        && matrixPopMethod != null) {
                    matrixPushMethod.invoke(matrices);
                    matrixTranslate3fMethod.invoke(matrices, 0f, 0f, 190f);
                    pushed = true;
                }
                Function<Identifier, Object> layerFn = id -> {
                    try {
                        return getGuiTexturedLayerMethod.invoke(null, id);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                };
                drawTextureLayerMethod.invoke(context, layerFn, texture, x, y, 0f, 0f, width, height, width, height);
                if (pushed) {
                    matrixPopMethod.invoke(matrices);
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to draw texture", e);
        }
    }

    private static synchronized void initTextureMethods() {
        if (textureLookupDone)
            return;
        textureLookupDone = true;

        // 1.21.6–1.21.11: locate DrawContext.drawTexturedQuad by exact parameter signature (works in both Yarn dev and intermediary prod)
        for (Method m : DrawContext.class.getMethods()) {
            if (m.getParameterCount() == 9 && m.getReturnType() == void.class) {
                Class<?>[] p = m.getParameterTypes();
                if (p[0] == Identifier.class && p[1] == int.class && p[2] == int.class && p[3] == int.class
                        && p[4] == int.class && p[5] == float.class && p[6] == float.class
                        && p[7] == float.class && p[8] == float.class) {
                    drawTexturedQuadMethod = m;
                    return;
                }
            }
        }

        // 1.21.4–1.21.5 fallback: locate DrawContext.drawTexture(Function, Identifier, ...) + RenderLayer.getGuiTextured via MappingResolver
        try {
            for (Method m : DrawContext.class.getMethods()) {
                if (m.getParameterCount() == 10 && m.getReturnType() == void.class) {
                    Class<?>[] p = m.getParameterTypes();
                    if (p[0] == Function.class && p[1] == Identifier.class && p[2] == int.class && p[3] == int.class
                            && p[4] == float.class && p[5] == float.class && p[6] == int.class && p[7] == int.class
                            && p[8] == int.class && p[9] == int.class) {
                        drawTextureLayerMethod = m;
                        break;
                    }
                }
            }
            if (drawTextureLayerMethod == null) {
                throw new NoSuchMethodException("DrawContext.drawTexture(Function, Identifier, ...) not found");
            }

            MappingResolver mr = resolver();
            String renderLayerName = mr.mapClassName("intermediary", "net.minecraft.class_1921");
            Class<?> renderLayerClass = Class.forName(renderLayerName);
            String getGuiTexturedName = mr.mapMethodName("intermediary", "net.minecraft.class_1921",
                    "method_62277", "(Lnet/minecraft/class_2960;)Lnet/minecraft/class_1921;");
            getGuiTexturedLayerMethod = renderLayerClass.getMethod(getGuiTexturedName, Identifier.class);

            try {
                String msInterm = "net.minecraft.class_4587";
                String msName = mr.mapClassName("intermediary", msInterm);
                Class<?> msClass = Class.forName(msName);
                matrixPushMethod = msClass.getMethod(mr.mapMethodName("intermediary", msInterm, "method_22903", "()V"));
                matrixPopMethod = msClass.getMethod(mr.mapMethodName("intermediary", msInterm, "method_22909", "()V"));
                matrixTranslate3fMethod = msClass.getMethod(
                        mr.mapMethodName("intermediary", msInterm, "method_46416", "(FFF)V"),
                        float.class, float.class, float.class);
            } catch (Exception ignored) {
            }
        } catch (Exception e) {
            throw new RuntimeException("Could not resolve DrawContext.drawTexture", e);
        }
    }

    public static int getKeyEventKey(KeyEvent event) {
        try {
            if (keyEventKeyMethod == null && keyEventKeyField == null) {
                try {
                    keyEventKeyMethod = KeyEvent.class.getMethod("key");
                } catch (NoSuchMethodException e) {
                    keyEventKeyField = KeyEvent.class.getField("key");
                }
            }
            return keyEventKeyMethod != null ? (int) keyEventKeyMethod.invoke(event) : keyEventKeyField.getInt(event);
        } catch (Exception e) {
            throw new RuntimeException("Failed to read KeyEvent key", e);
        }
    }

    public static int getKeyEventModifiers(KeyEvent event) {
        try {
            if (keyEventModsMethod == null && keyEventModsField == null) {
                try {
                    keyEventModsMethod = KeyEvent.class.getMethod("modifiers");
                } catch (NoSuchMethodException e) {
                    keyEventModsField = KeyEvent.class.getField("modifiers");
                }
            }
            return keyEventModsMethod != null ? (int) keyEventModsMethod.invoke(event)
                    : keyEventModsField.getInt(event);
        } catch (Exception e) {
            throw new RuntimeException("Failed to read KeyEvent modifiers", e);
        }
    }

    public static ClickEvent copyToClipboard(String text) {
        return createTextClickEvent("net.minecraft.class_2558$class_10606", "COPY_TO_CLIPBOARD", text);
    }

    public static ClickEvent openFile(String path) {
        return createTextClickEvent("net.minecraft.class_2558$class_10607", "OPEN_FILE", path);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static ClickEvent createTextClickEvent(String intermediaryRecordClass, String legacyEnumName, String arg) {
        try {
            String mapped = resolver().mapClassName("intermediary", intermediaryRecordClass);
            Class<?> sub = Class.forName(mapped);
            Constructor<?> ctor = sub.getConstructor(String.class);
            return (ClickEvent) ctor.newInstance(arg);
        } catch (Exception e) {
            try {
                for (Class<?> inner : ClickEvent.class.getDeclaredClasses()) {
                    if (inner.isEnum()) {
                        Object action = Enum.valueOf((Class<Enum>) inner, legacyEnumName);
                        Constructor<ClickEvent> ctor = ClickEvent.class.getConstructor(inner, String.class);
                        return ctor.newInstance(action, arg);
                    }
                }
            } catch (Exception ignored) {
            }
            return null;
        }
    }

    public static HoverEvent showText(Text text) {
        try {
            String mapped = resolver().mapClassName("intermediary", "net.minecraft.class_2568$class_10613");
            Class<?> sub = Class.forName(mapped);
            Constructor<?> ctor = sub.getConstructor(Text.class);
            return (HoverEvent) ctor.newInstance(text);
        } catch (Exception e) {
            try {
                for (Class<?> inner : HoverEvent.class.getDeclaredClasses()) {
                    for (Field f : inner.getFields()) {
                        if (Modifier.isStatic(f.getModifiers()) && f.getType() == inner
                                && f.getName().contains("SHOW_TEXT")) {
                            Object action = f.get(null);
                            Constructor<HoverEvent> ctor = HoverEvent.class.getConstructor(inner, Object.class);
                            return ctor.newInstance(action, text);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            return null;
        }
    }

    public static void interactEntityAt(ClientPlayerInteractionManager im, ClientPlayerEntity player, Entity target,
            Vec3d pos, Hand hand) {
        if (im == null || player == null || target == null)
            return;
        EntityHitResult hitResult = new EntityHitResult(target, pos);
        ActionResult res = im.interactEntityAtLocation(player, target, hitResult, hand);
        if (!res.isAccepted()) {
            im.interactEntity(player, target, hand);
        }
    }

    public static boolean isShiftDown() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getWindow() == null)
            return false;
        long handle = mc.getWindow().getHandle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
    }

    public static boolean isLeftMouseDown() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getWindow() == null)
            return false;
        return GLFW.glfwGetMouseButton(mc.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    private static Method findMethod(Class<?> clazz, Class<?> returnType, String... names) {
        for (String name : names) {
            if (name == null)
                continue;
            try {
                Method m = clazz.getMethod(name);
                if (returnType == null || returnType.isAssignableFrom(m.getReturnType())) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (NoSuchMethodException ignored) {
            }
        }

        if (returnType != null) {
            for (Method m : clazz.getMethods()) {
                if (Modifier.isPublic(m.getModifiers()) &&
                        m.getParameterCount() == 0 &&
                        returnType.isAssignableFrom(m.getReturnType())) {
                    return m;
                }
            }
        }

        String returnTypeName = returnType != null ? returnType.getSimpleName() : "any type";
        throw new RuntimeException("Could not find method returning " + returnTypeName + " in "
                + clazz.getSimpleName() + " with candidates " + Arrays.toString(names));
    }
}
