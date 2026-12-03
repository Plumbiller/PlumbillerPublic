package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.compat.CompatCommand;
import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

/**
 * Exports all custom map names observed during the current session to a text file.
 */
public class ExportMapNamesCommand extends CompatCommand {
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    public ExportMapNamesCommand() {
        super("exportmapnames", "Exports map names seen this session to a text file.");
    }

    @Override
    public void buildCompat(CompatLiteral builder) {
        builder.executes(ctx -> {
            Set<String> names = MapStateTracker.getSeenMapNames();
            if (names.isEmpty()) {
                error("No named maps have been seen this session.");
                return SINGLE_SUCCESS;
            }
            List<String> sorted = names.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
            Path outFile = FileManager.getMapExportsDir()
                    .resolve("map_names_" + TS_FMT.format(LocalDateTime.now()) + ".txt");
            try {
                Files.createDirectories(outFile.getParent());
                Files.writeString(outFile, String.join(System.lineSeparator(), sorted) + System.lineSeparator(),
                        StandardCharsets.UTF_8);
            } catch (IOException e) {
                error("Failed to export map names: " + e.getMessage());
                return SINGLE_SUCCESS;
            }

            if (mc.player != null) {
                MutableComponent msg = Component.literal("Exported " + sorted.size() + " map name(s) to ")
                        .withStyle(ChatFormatting.GREEN)
                        .append(Component.literal(outFile.getFileName().toString()).withStyle(ChatFormatting.AQUA));
                var click = MultiVersionCompat.openFile(outFile.toAbsolutePath().toString());
                var hover = MultiVersionCompat.showText(Component.literal("Open " + outFile));
                msg = msg.withStyle(s -> {
                    if (click != null)
                        s = s.withClickEvent(click);
                    if (hover != null)
                        s = s.withHoverEvent(hover);
                    return s;
                });
                MultiVersionCompat.displayClientMessage(mc.player, msg, false);
            } else {
                info("Exported " + sorted.size() + " map name(s) to " + outFile.getFileName());
            }
            return SINGLE_SUCCESS;
        });
    }
}
