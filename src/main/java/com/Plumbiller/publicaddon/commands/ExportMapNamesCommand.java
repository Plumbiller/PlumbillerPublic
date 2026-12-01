package com.Plumbiller.publicaddon.commands;

import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.command.CommandSource;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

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
public class ExportMapNamesCommand extends Command {
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    public ExportMapNamesCommand() {
        super("exportmapnames", "Exports map names seen this session to a text file.");
    }

    @Override
    public void build(LiteralArgumentBuilder<CommandSource> builder) {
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
                MutableText msg = Text.literal("Exported " + sorted.size() + " map name(s) to ")
                        .formatted(Formatting.GREEN)
                        .append(Text.literal(outFile.getFileName().toString()).formatted(Formatting.AQUA));
                var click = MultiVersionCompat.openFile(outFile.toAbsolutePath().toString());
                var hover = MultiVersionCompat.showText(Text.literal("Open " + outFile));
                msg = msg.styled(s -> {
                    if (click != null)
                        s = s.withClickEvent(click);
                    if (hover != null)
                        s = s.withHoverEvent(hover);
                    return s;
                });
                mc.player.sendMessage(msg, false);
            } else {
                info("Exported " + sorted.size() + " map name(s) to " + outFile.getFileName());
            }
            return SINGLE_SUCCESS;
        });
    }
}
