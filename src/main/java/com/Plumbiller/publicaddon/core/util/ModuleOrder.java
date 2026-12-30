package com.Plumbiller.publicaddon.core.util;

import java.util.List;
import java.util.Locale;

public final class ModuleOrder {
    private static final List<String> ORDER = List.of("auto-shoot", "auto-beacon", "auto-rename", "spleef",
            "skin-flicker", "anti-skin-flicker", "feet-licker", "cactus-no-hurt", "custom-capes", "better-tab-fix",
            "display-future-items", "chat-highlight", "ignore", "naked",
            "restricted-areas", "whisper-logger", "plumbiller-chat", "mapart-helper");

    private ModuleOrder() {}

    public static int rank(String name) {
        int index = ORDER.indexOf(name.toLowerCase(Locale.ROOT).replace(' ', '-'));
        return index < 0 ? ORDER.size() : index;
    }
}
