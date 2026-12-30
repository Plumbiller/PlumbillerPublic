package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.modules.CapeArt;
import java.util.List;

final class CapeCollection {
    // Each row is drawn in editor orientation. Dots use the background shade.
    private static final List<CapeLibrary.Preset> ORIGINALS = List.of(
        draw("Kitsune", 0, new int[]{1, 6, 7, 4, 5, 10},
                "....22....", "...2552...", "2...22...2", "42......24",
                "4124444214", "4212442124", "4442222444", "4244224424",
                "4xx4444xx4", ".42244224.", ".24411442.", "..342243..",
                "...3443...", "..215512..", "..2.11.2..", ".55....55."),
        draw("Red Shrine", 1, new int[]{18, 1, 6, 7, 9, 11},
                ".......*..", "...4444...", "..445544..", ".44555544.",
                "1111111111", ".33333333.", "..235532..", "3333333333",
                "..235532..", "..23..32..", "1123..3211", "1223..3221",
                "1111441111", "...4554...", "..455554..", ".45555554."),
        draw("Mana Flask", 2, new int[]{1, 22, 23, 17, 21, 5},
                "..........", "....44....", "...2442...", "..555555..",
                "...41.4...", "...4..4...", "..45..14..", ".45..3..4.",
                "45.3...114", "45~~~~~~~4", "4333353334", "4233333234",
                ".42222224.", "..444444..", "...1111...", ".........."),
        draw("Moon Ronin", 0, new int[]{18, 1, 7, 9, 10, 11},
                "....3333..", "...344433.", "..3444333.", "..3411333.",
                "...11113..", "..111111..", ".11222211.", "1111111111",
                "...5..5...", "..111111.4", ".22222224.", "22.11114..",
                "2.1111411.", ".11114111.", ".111411111", "1114111111"),
        draw("Pocket Ghost", 2, new int[]{22, 1, 23, 24, 5, 26},
                "..........", "..*.......", ".......2..", "...3333...",
                "..344443..", ".34444443.", ".44x44x44.", ".44544544.",
                "3444114443", "3444444443", ".34444443.", ".34344343.",
                "..3.33.3..", "..........", "...1111...", ".........."),
        draw("Gilded Blade", 0, new int[]{18, 1, 19, 21, 5, 10},
                ".....*....", "....34....", "....34....", "....34....",
                "....34..*.", ".*..34....", "....34....", "....34....",
                ".5..34..5.", ".55522555.", "....55....", "....11....",
                "....11....", "...5555...", "....55....", ".........."),
        draw("Deep Space", 1, new int[]{1, 18, 19, 20, 21, 11},
                "..5.......", ".......*..", "....222...", "..233443..",
                ".23333332.", ".233332225", "1233322551", "122225511.",
                "122551111.", ".5511111..", "51.1111...", "..........",
                "..*....5..", "....5.....", "..........", "..111111.."),
        draw("Moss Slime", 2, new int[]{18, 12, 13, 14, 15, 1},
                "..........", ".......5..", "......43..", "...3.43...",
                "....33....", "...3333...", "..344333..", ".34433333.",
                ".34333333.", "333x33x333", "3333333333", "2333113332",
                ".22222222.", "..111111..", "1111111111", "1221122112"),
        draw("Neon Mech", 1, new int[]{1, 18, 19, 17, 5, 26},
                "3........3", ".3..44..3.", "..344443..", ".22444422.",
                "1244224421", "1241111421", "124~33~421", ".24111142.",
                ".12455421.", "..145541..", "11.1441.11", "241.11.142",
                "2441221442", "1221331221", ".11.33.11.", "....11...."),
        draw("Fire Camp", 0, new int[]{1, 28, 7, 9, 10, 11},
                "......5...", "..*.......", "..........", ".......2..",
                "....2.....", "....32....", "...232..2.", ".2.233.32.",
                ".323~3232.", ".2334~332.", "..3~5543..", "...3443...",
                ".11....11.", ".43111134.", "..111111..", ".........."),
        draw("Sakura Cat", 2, new int[]{27, 25, 26, 28, 1, 10},
                "..2....2..", ".222..222.", "..1....1..", ".4......4.",
                ".44....44.", ".42444424.", ".44444444.", "4444444444",
                "44xx44xx44", "4222442224", ".44411444.", "..444444..",
                ".11155111.", "..441144..", ".44444444.", ".55444455."),
        draw("Abyss Eye", 2, new int[]{1, 22, 23, 25, 26, 5},
                "....11....", "...1221...", "..12..21..", ".12....21.",
                ".2..33..2.", "..334433..", ".34411443.", "3454114443",
                "3444114443", ".34411443.", "..334433..", ".2..33..2.",
                ".12....21.", "..12..21..", "...1221...", "....11...."),
        draw("Sky Whale", 0, new int[]{19, 18, 20, 21, 4, 5},
                "....55....", "...5555...", ".55....55.", "..........",
                "...5......", "..5.5...22", "...22...22", ".222222.2.",
                "222222222.", "225122221.", "43333331..", ".444441...",
                "...21.....", "....1.....", ".55....555", "5555..5555"),
        draw("Save Point", 1, new int[]{1, 6, 7, 8, 5, 10},
                "....*.....", "..........", ".222..222.", "2333223332",
                "2343223322", "2332222222", "2222222222", ".22222221.",
                "..222221..", "...2221...", "....21....", "..........",
                "..555555..", ".55111155.", "..555555..", ".........."),
        draw("Storm Peak", 0, new int[]{18, 1, 19, 20, 21, 5},
                ".5....444.", ".....44444", "..*..44444", "......444.",
                "....5.....", "...555....", "...5455...", "..544345..",
                "..433234..", ".43322234.", ".332212234", "2322111222",
                "2211111121", "1111111111", "..33333...", ".22222222."),
        draw("Arcade UFO", 1, new int[]{18, 1, 22, 23, 17, 5},
                ".5......*.", "..........", "....44....", "...4554...",
                "..444444..", ".22222222.", "2333333332", "1~11~11~11",
                "..111111..", "....44....", "...4444...", "...4554...",
                "..445544..", "..444444..", ".44444444.", "1111111111"),
        draw("Bone King", 0, new int[]{1, 2, 3, 4, 5, 10},
                "5...55...5", "55.5555.55", ".55555555.", ".51155115.",
                ".55555555.", "..344443..", ".34444443.", ".44144144.",
                ".41144114.", ".34411443.", "..344443..", "...4141...",
                "...3131...", "..11..11..", ".11....11.", ".........."),
        draw("Lucky Roll", 1, new int[]{22, 1, 23, 24, 5, 10},
                ".......*..", "..*.......", "..........", ".4444444..",
                "441444143.", "4444444432", "4444144432", "4444444432",
                "4414441432", "4444444432", ".333333332", "..2222222.",
                "..........", "...5555...", "..........", ".........."),
        draw("Black Lotus", 2, new int[]{1, 12, 14, 25, 26, 27},
                "..........", "....44....", "...4554...", ".4.4554.4.",
                ".54455445.", ".45544554.", "3.454454.3", "4434444344",
                ".44344344.", "..433334..", "...3333...", "11..22..11",
                ".11222211.", "..111111..", "....22....", "....11...."),
        draw("Star Scout", 1, new int[]{18, 1, 19, 20, 4, 5},
                "..*.......", "......5...", "...4444...", "..455554..",
                ".45111154.", ".41133114.", ".41351114.", ".41111114.",
                "..444444..", ".54422445.", "45.4334.54", "44.4444.44",
                "..441144..", "..441144..", "..11..11..", "..........")
    );

    private static List<CapeLibrary.Preset> collection() {
        var result = new java.util.ArrayList<>(ORIGINALS);
        var groups = new java.util.LinkedHashMap<String, List<CapeLibrary.Preset>>();
        try (var input = CapeCollection.class.getResourceAsStream("/assets/publicaddon/capes/illustrations.tsv")) {
            if (input == null) throw new java.io.IOException("Missing cape illustrations");
            for (String line : new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines().toList()) {
                String[] fields = line.split("\t");
                String genre = fields[0], title = fields[1], pixels = fields[2];
                if (pixels.length() != 110) throw new java.io.IOException("Invalid cape grid for " + title);
                var group = groups.computeIfAbsent(genre, ignored -> new java.util.ArrayList<>());
                boolean animated = (group.size() + groups.size()) % 2 == 1;
                group.add(new CapeLibrary.Preset(title + (animated ? " Animated" : " Static"), genre,
                        () -> illustrate(genre, pixels, animated)));
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        // Deal one of each genre onto the page before repeating a genre.
        for (int i = 0; ; i++) {
            int before = result.size();
            for (var group : groups.values()) if (i < group.size()) result.add(group.get(i));
            if (result.size() == before) return List.copyOf(result);
        }
    }

    static final List<CapeLibrary.Preset> DESIGNS = collection();

    private static CapeArt illustrate(String genre, String pixels, boolean animated) {
        CapeArt art = new CapeArt();
        art.sync = true;
        art.cape.fps = art.wings.fps = 6;
        int[] frequency = new int[30];
        int ink = 0;
        for (int i = 0; i < pixels.length(); i++) {
            int color = pixels.charAt(i) - 'A' + 1;
            if (color > 0) { frequency[color]++; ink++; }
        }
        int accent = 0;
        for (int i = 6; i < 30; i++) if (frequency[i] > frequency[accent]) accent = i;
        if (accent == 0) accent = 17;
        int seed = Math.floorMod(pixels.hashCode(), 120);
        int sky = switch (genre) {
            case "Ocean", "Weather", "Travel", "Birds" -> 18;
            case "Bugs", "Wildlife", "Garden" -> 12;
            case "Japan", "Sweets", "Festivals" -> 6;
            case "Arcade", "Music", "Fantasy", "Art" -> 22;
            default -> 1;
        };
        if (frequency[sky] * 6 > ink) sky = sky == 1 ? 19 : 1;
        if (sky == 12 && frequency[12] + frequency[13] + frequency[14] > ink / 3) sky = 18;
        if (sky == 6 && frequency[6] + frequency[7] > ink / 4) sky = 1;
        if (sky == 18 && frequency[18] + frequency[19] > ink / 3) sky = 24;
        if ((frequency[1] + frequency[2] + frequency[28]) * 3 > ink) sky = 24;
        int light = sky == 24 ? 22 : switch (genre) {
            case "Ocean", "Weather", "Space", "Tech" -> 17;
            case "Garden", "Wildlife", "Bugs" -> 15;
            case "Music", "Sweets", "Pets" -> 26;
            default -> 10;
        };
        if (accent == sky) accent = light;

        for (int frame = 0; frame < (animated ? 12 : 1); frame++) {
            if (frame > 0) {
                art.cape.frames.add(new byte[art.cape.size]);
            }
            byte[] cape = art.cape.frames.get(frame);
            int tick = animated ? frame : 0;
            int bob = animated && tick >= 3 && tick < 9 ? 1 : 0;
            int top = switch (genre) {
                case "Music" -> 1;
                case "Sports", "Arcade" -> 1 + Math.abs(6 - tick) * 3 / 6;
                case "Ocean", "Birds", "Fantasy", "Space", "Weather", "Bugs", "Travel" -> 2 - bob;
                default -> 2;
            };
            if (!animated) top = 2;
            for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++) {
                int color = sky;
                int phase = (x * 7 + seed + tick) % 12;
                int drift = (y + tick + x * 3 + seed) % 12;
                switch (genre) {
                    case "Music" -> {
                        int bar = 1 + Math.abs(phase - 6) / 2;
                        if (y >= 16 - bar) color = y == 16 - bar ? 5 : light;
                    }
                    case "Sports", "Arcade" -> {
                        if (y == 15) color = x % 2 == 0 ? light : accent;
                        if (y == 14 && x >= 3 && x <= 6) color = 2;
                        if ((x == 0 || x == 9) && drift == 0) color = light;
                    }
                    case "Ocean" -> {
                        if (y == 15 || (y == 14 && phase < 5)) color = 16;
                        if (drift == 0 && (x == 1 || x == 7 || x == 9)) color = 21;
                    }
                    case "Kitchen", "Sweets", "Fruit" -> {
                        if (y >= 14) color = (x / 2 + y) % 2 == 0 ? accent : light;
                        if (y < 3 && (x + y + tick / 3) % 4 == 0) color = 4;
                    }
                    case "Garden", "Wildlife", "Bugs", "Pets", "Birds" -> {
                        if (y == 15 || y == 14 && phase < 6) color = sky == 12 ? 13 : 12;
                        if (y == 13 && phase < 2) color = 14;
                        if (y < 5 && drift == 0 && x % 3 == 0) color = light;
                    }
                    case "Japan", "Festivals", "Art" -> {
                        if ((y + 12 - tick + 2 * x + seed) % 12 == 0 && x % 3 == 1) color = 27;
                        if (y == 15 || y == 14 && x % 3 == 1) color = light;
                    }
                    case "Travel", "Tech" -> {
                        if (y == 14) color = (x + tick) % 4 < 2 ? 5 : 2;
                        if (y == 15) color = accent;
                        if (y == 0 && phase < 3) color = light;
                    }
                    default -> {
                        if ((x * 17 + y * 7 + seed) % 23 == 0) color = phase < 4 ? 5 : light;
                        if (y == 15 && Math.abs(phase - 6) <= 2) color = accent;
                    }
                }
                if (y >= top && y < top + 11) {
                    int pixel = pixels.charAt((y - top) * 10 + x) - 'A' + 1;
                    if (pixel > 0) color = pixel;
                }
                cape[CapeArt.editorPixel(0, 0, x, y)] = (byte) color;
            }
            CapeArt.fillSides(cape, 0);
        }
        paintWings(art, accent, light, seed);
        return art;
    }

    private static void paintWings(CapeArt art, int accent, int light, int phase) {
        // Place the complete subject over the broad section of each wing. Sample the
        // cape edges for the shoulder and carry its colors into the flight feathers.
        art.wings.frames.clear();
        for (int t = 0; t < 12; t++) {
            byte[] source = art.cape.frames.get(t % art.cape.frames.size());
            byte[] wings = new byte[art.wings.size];
            for (int x = 0; x < 10; x++) {
                int end = 19;
                while (!CapeArt.onModel(160, 0, x, end)) end--;
                for (int y = 0; y <= end; y++) {
                    if (!CapeArt.onModel(160, 0, x, y)) continue;
                    int row = Math.clamp(y - 2, 0, 15);
                    int color = source[CapeArt.editorPixel(0, 0, x, row)] & 255;
                    int distance = end - y;
                    int pulse = Math.floorMod(t + phase - x - 2 * distance, 12);
                    if (distance <= 2 && y >= 15) {
                        if (distance == 0 || x % 3 == 0) color = accent;
                        if (pulse < 2) color = light == accent ? 5 : light;
                    } else if (y < 3 && x + y < 6) {
                        color = pulse < 2 ? 5 : y == 0 ? light : accent;
                    }
                    wings[CapeArt.editorPixel(160, 0, x, y)] = (byte) color;
                }
            }
            CapeArt.fillSides(wings, 160);
            CapeArt.mirror(wings, 360);
            art.wings.frames.add(wings);
        }
    }

    private static CapeLibrary.Preset draw(String name, int wing, int[] palette, String... rows) {
        CapeArt art = new CapeArt();
        art.sync = true;
        art.cape.fps = art.wings.fps = 5;
        boolean animated = String.join("", rows).matches(".*[x*~].*");
        for (int tick = 0; tick < (animated ? 12 : 1); tick++) {
            if (tick > 0) {
                art.cape.frames.add(new byte[art.cape.size]);
            }
            byte[] cape = art.cape.frames.get(tick);
            boolean floating = name.equals("Pocket Ghost") || name.equals("Arcade UFO") || name.equals("Star Scout");
            int bottom = name.equals("Pocket Ghost") ? 14 : 15;
            boolean raised = floating && tick >= 3 && tick < 9;
            java.util.Arrays.fill(cape, (byte) palette[0]);
            for (int y = 0; y < 16; y++) for (int x = 0; x < 10; x++) {
                char mark = rows[y].charAt(x);
                int shade = switch (mark) {
                    case '.' -> 0;
                    case 'x' -> tick == 9 ? 1 : 5;
                    case '*' -> switch ((tick + x + y) % 12) {
                        case 0, 4 -> 3;
                        case 1, 3 -> 4;
                        case 2 -> 5;
                        default -> 0;
                    };
                    case '~' -> (x + y + tick) % 4 < 2 ? 5 : 3;
                    default -> mark - '0';
                };
                if (name.equals("Fire Camp") && y >= 4 && y <= 11 && shade >= 2)
                    shade = Math.min(5, shade + ((tick + x * 3 + y) % 3) - 1);
                if (name.equals("Mana Flask") && x == 5 && y == 10 - tick % 6) shade = 5;
                if (name.equals("Gilded Blade") && y == tick && y > 0 && y < 9 && x == 4) shade = 5;
                if (raised && y == 14 && bottom == 14 && (x == 3 || x == 6)) shade = 0;
                int dy = raised && y >= 2 && y < bottom ? -1 : 0;
                cape[CapeArt.editorPixel(0, 0, x, y + dy)] = (byte) palette[shade];
            }
            CapeArt.fillSides(cape, 0);
        }
        paintWings(art, palette[3], palette[5], wing + Math.floorMod(name.hashCode(), 12));
        return new CapeLibrary.Preset(name + (animated ? " Animated" : " Static"), art, null);
    }
}
