package com.Plumbiller.publicaddon.modules;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class CapeArt {
    public static final int LIMIT = 32, MAGIC = 0x50434132, MAX = 11 + LIMIT * 1412 + 2 * (1 + 226 * 4);
    public static final String[] MODES = {"Loop", "Ping-pong", "Random"};
    public static final String[] FACES = {"Outside", "Inside", "Left", "Right", "Top", "Bottom"};
    public final Track cape = new Track(372), wings = new Track(1040);
    public boolean sync;

    public static final class Track {
        public final int size;
        public final List<byte[]> frames = new ArrayList<>();
        public int fps = 8, mode;
        public int[] palette = CustomCapes.COLORS;
        public int color(int index) { return palette[index & 255]; }

        public Track(int size) {
            this.size = size;
            frames.add(new byte[size]);
        }
        public int index(long time, int count) {
            if (count == 1) return 0;
            long tick = time / 1_000_000_000L * fps + time % 1_000_000_000L * fps / 1_000_000_000L;
            if (mode == 1) return Math.abs(Math.floorMod(tick + count - 1, 2 * count - 2) - count + 1);
            if (mode == 2) {
                long z = tick * 0x9e3779b97f4a7c15L;
                return Math.floorMod(z ^ (z >>> 32), count);
            }
            return Math.floorMod(tick, count);
        }
        public void copyFrom(Track other) {
            palette = other.palette;
            frames.clear();
            for (byte[] frame : other.frames) frames.add(frame.clone());
            fps = other.fps;
            mode = other.mode;
        }
    }

    public Track track(int part) { return part == 0 ? cape : wings; }
    public int index(int part, long time) {
        Track t = track(part);
        return (sync ? cape : t).index(time, t.frames.size());
    }

    public CapeArt copy() {
        CapeArt result = new CapeArt();
        result.cape.copyFrom(cape);
        result.wings.copyFrom(wings);
        result.sync = sync;
        return result;
    }

    // Each frame stores both broad faces followed by the four narrow strips.
    public static int width(int part, int face) {
        return face == 2 || face == 3 ? (part == 0 ? 1 : 2) : 10;
    }
    public static int height(int part, int face) {
        return face >= 4 ? (part == 0 ? 1 : 2) : (part == 0 ? 16 : 20);
    }
    public static int offset(int part, int face) {
        int base = part == 360 ? 520 : 0;
        for (int i = 0; i < face; i++) base += width(part, i) * height(part, i);
        return base;
    }
    // Minecraft rotates the cape by 180 degrees relative to the wings. Keep stored UV order intact.
    public static int editorOffset(int part, int face) {
        return offset(part, part == 0 && face < 2 ? 1 - face : face);
    }

    public static int editorPixel(int part, int face, int x, int y) {
        int w = width(part, face);
        return editorOffset(part, face) + y * w + (part == 0 && face < 2 ? w - 1 - x : x);
    }

    public static boolean onModel(int part, int face, int x, int y) {
        if (x < 0 || y < 0 || x >= width(part, face) || y >= height(part, face)) return false;
        if (part == 0) return true;
        int col = switch (face) {
            case 2 -> 9;
            case 3 -> 0;
            case 1 -> x;
            default -> 9 - x;
        };
        return CustomCapes.editable(part, col, face == 4 ? 0 : face == 5 ? 19 : y);
    }
    public static void mirror(byte[] frame, int part) {
        for (int f = 0; f < 6; f++) {
            int w = width(part, f), h = height(part, f);
            int src = offset(520 - part, f == 2 ? 3 : f == 3 ? 2 : f);
            int dst = offset(part, f);
            for (int i = 0; i < w * h; i++)
                frame[dst + i] = frame[src + i / w * w + w - 1 - i % w];
        }
    }

    public static void fillSides(byte[] frame, int part) {
        int outside = editorOffset(part, 0);
        int h = height(part, 0);
        for (int f = 1; f < 6; f++) {
            int w = width(part, f), base = editorOffset(part, f);
            for (int y = 0; y < height(part, f); y++) for (int x = 0; x < w; x++) {
                int col = f == 2 ? 0 : f == 3 ? 9 : f == 1 ? 9 - x : x;
                int row = f == 4 ? 0 : f == 5 ? h - 1 : y;
                if (part == 0 && f != 1) col = 9 - col;
                frame[base + y * w + x] = frame[outside + row * 10 + col];
            }
        }
    }

    public boolean linked(int part) {
        for (byte[] frame : track(part).frames) {
            byte[] copy = frame.clone();
            fillSides(copy, part);
            if (!Arrays.equals(copy, frame)) return false;
        }
        return true;
    }

    public static CapeArt legacy(byte[] data) {
        CapeArt art = new CapeArt();
        for (int part : new int[]{0,160,360}) {
            byte[] frame = art.track(part).frames.getFirst();
            int outside = editorOffset(part, 0);
            for (int y = 0; y < height(part, 0); y++) for (int x = 0; x < 10; x++) {
                if (onModel(part, 0, x, y)) frame[outside + y * 10 + x] = data[part + y * 10 + 9 - x];
            }
            fillSides(frame, part);
        }
        return art;
    }

    public byte[] encode() {
        boolean extended = cape.palette.length > 30 || wings.palette.length > 30;
        int extra = extended ? 2 + 4 * (cape.palette.length + wings.palette.length - 60) : 0;
        ByteBuffer out = ByteBuffer.allocate(11 + extra + cape.size * cape.frames.size() + wings.size * wings.frames.size());
        out.putInt(extended ? MAGIC + 1 : MAGIC).put((byte)(sync ? 1 : 0));
        for (Track t : List.of(cape, wings)) {
            if (extended) {
                out.put((byte)(t.palette.length - 30));
                for (int i = 30; i < t.palette.length; i++) out.putInt(t.palette[i]);
            }
            out.put((byte)t.frames.size()).put((byte)t.fps).put((byte)t.mode);
            for (byte[] frame : t.frames) out.put(frame);
        }
        return out.array();
    }

    public static CapeArt read(ByteBuffer in) throws IOException {
        boolean extended = in.remaining() >= 4 && in.getInt(in.position()) == MAGIC + 1;
        if (!extended && (in.remaining() < 4 || in.getInt(in.position()) != MAGIC)) {
            int len = in.remaining() == 360 ? 360 : 560;
            if (in.remaining() < len) throw new IOException("Short design");
            byte[] data = new byte[560];
            in.get(data, 0, len);
            if (len == 360) CustomCapes.mirrorWing(data, 360);
            if (!CustomCapes.valid(data)) throw new IOException("Bad palette");
            return legacy(data);
        }
        if (in.remaining() < 11) throw new IOException("Missing tracks");
        in.getInt();
        CapeArt art = new CapeArt();
        art.sync = in.get() != 0;
        for (Track t : List.of(art.cape, art.wings)) {
            if (extended) {
                if (!in.hasRemaining()) throw new IOException("Missing palette");
                int extra = Byte.toUnsignedInt(in.get());
                if (extra > 226 || in.remaining() < extra * 4) throw new IOException("Invalid palette");
                t.palette = Arrays.copyOf(CustomCapes.COLORS, 30 + extra);
                for (int i = 30; i < t.palette.length; i++) t.palette[i] = in.getInt();
            }
            if (in.remaining() < 3) throw new IOException("Missing track");
            int count = in.get();
            t.fps = in.get();
            t.mode = in.get();
            if (count < 1 || count > LIMIT || t.fps < 1 || t.fps > 30 || t.mode < 0 ||
                    t.mode >= MODES.length || in.remaining() < count * t.size) throw new IOException("Bad timeline");
            t.frames.clear();
            for (int i = 0; i < count; i++) {
                byte[] frame = new byte[t.size];
                in.get(frame);
                for (byte value : frame) if (Byte.toUnsignedInt(value) >= t.palette.length) throw new IOException("Bad pixel");
                t.frames.add(frame);
            }
        }
        return art;
    }
}
