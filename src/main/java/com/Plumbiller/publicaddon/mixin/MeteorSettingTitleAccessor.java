package com.Plumbiller.publicaddon.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "meteordevelopment.meteorclient.settings.Setting", remap = false)
public interface MeteorSettingTitleAccessor {
    @Mutable
    @Accessor("title")
    void plumbiller$setTitle(String title);
}
