package ch.onixresearch.rexbridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Canonical 6-pack hardware theming registry matching desktop design-tokens.ncl
 * with 100% hex parity, WCAG luminance/contrast math, and canonical host-space colors.
 * Pure Java (zero android.* dependencies) so it executes directly in host JDK tests.
 */
public final class ThemePackRegistry {
    public static final String PACK_OP_XY = "op-xy";
    public static final String PACK_OP_1_FIELD = "op-1-field";
    public static final String PACK_BRAUN_TP1 = "braun-tp1";
    public static final String PACK_E_INK_FOCUS = "e-ink-focus";
    public static final String PACK_KANAGAWA = "kanagawa";
    public static final String PACK_TOKYO_NIGHT = "tokyo-night";

    public static final String MODE_DARK = "dark";
    public static final String MODE_LIGHT = "light";

    public static final String DENSITY_COMPACT = "compact";
    public static final String DENSITY_STUDIO = "studio";
    public static final String DENSITY_ZEN = "zen";

    public static final String SHADER_NONE = "none";
    public static final String SHADER_SUBTLE_GRAIN = "subtle-grain";
    public static final String SHADER_CRT_LOTTES = "crt-lottes";

    public static final String PATTERN_BRAUN_GRILLE = "braun-grille";
    public static final String PATTERN_ETCHED_GRID = "etched-grid";
    public static final String PATTERN_MICRO_GRID = "micro-grid";
    public static final String PATTERN_PAPER_FIDUCIALS = "paper-fiducials";

    public static final List<String> CANONICAL_HOST_NAMES = Collections.unmodifiableList(Arrays.asList(
            "workstation",
            "node3",
            "node1",
            "node2",
            "britton-air",
            "instantfill-vm",
            "cproof-brittonr"
    ));

    public static final class Pack {
        public final String id;
        public final String label;
        public final String shortLabel;
        public final String mode;
        public final String pairId;

        public final int surfaceCanvas;
        public final int surfacePanel;
        public final int surfaceElevated;
        public final int hairline;
        public final int selection;

        public final int inkPrimary;
        public final int inkMuted;
        public final int inkSubtle;
        public final int inkInverse;

        public final int accentPrimary;
        public final int accentSecondary;
        public final int accentTertiary;
        public final int ok;
        public final int warn;
        public final int err;

        public final String wallpaperPattern;
        public final Map<String, Integer> hostSpaces;

        Pack(
                String id,
                String label,
                String shortLabel,
                String mode,
                String pairId,
                int surfaceCanvas,
                int surfacePanel,
                int surfaceElevated,
                int hairline,
                int selection,
                int inkPrimary,
                int inkMuted,
                int inkSubtle,
                int inkInverse,
                int accentPrimary,
                int accentSecondary,
                int accentTertiary,
                int ok,
                int warn,
                int err,
                String wallpaperPattern,
                Map<String, Integer> hostSpaces) {
            this.id = id;
            this.label = label;
            this.shortLabel = shortLabel;
            this.mode = mode;
            this.pairId = pairId;
            this.surfaceCanvas = surfaceCanvas;
            this.surfacePanel = surfacePanel;
            this.surfaceElevated = surfaceElevated;
            this.hairline = hairline;
            this.selection = selection;
            this.inkPrimary = inkPrimary;
            this.inkMuted = inkMuted;
            this.inkSubtle = inkSubtle;
            this.inkInverse = inkInverse;
            this.accentPrimary = accentPrimary;
            this.accentSecondary = accentSecondary;
            this.accentTertiary = accentTertiary;
            this.ok = ok;
            this.warn = warn;
            this.err = err;
            this.wallpaperPattern = wallpaperPattern;
            this.hostSpaces = Collections.unmodifiableMap(new LinkedHashMap<>(hostSpaces));
        }

        public boolean isDark() {
            return MODE_DARK.equals(mode);
        }

        public boolean isLight() {
            return MODE_LIGHT.equals(mode);
        }

        public boolean isDefaultOpxy() {
            return PACK_OP_XY.equals(id);
        }

        public int hostColor(String hostName) {
            String canonical = canonicalHostKey(hostName);
            Integer color = canonical != null ? hostSpaces.get(canonical) : null;
            return color != null ? color : accentSecondary;
        }
    }

    private static final List<Pack> PACKS;
    private static final Map<String, Pack> PACKS_BY_ID;

    static {
        List<Pack> list = new ArrayList<>(6);

        list.add(new Pack(
                PACK_OP_XY,
                "OP-XY",
                "OP-XY",
                MODE_DARK,
                PACK_OP_1_FIELD,
                0xFF000000, // canvas
                0xFF0E0E0E, // panel
                0xFF1A1A1A, // elevated
                0xFF262626, // hairline
                0xFF242424, // selection
                0xFFF2F1ED, // inkPrimary
                0xFFA8A8A4, // inkMuted
                0xFF6B6B68, // inkSubtle
                0xFF0A0A0A, // inkInverse
                0xFFFF4500, // accentPrimary
                0xFF7890A8, // accentSecondary
                0xFF2EBD6E, // accentTertiary
                0xFF2EBD6E, // ok
                0xFFE5A93C, // warn
                0xFFD9534F, // err
                PATTERN_BRAUN_GRILLE,
                hostMap(
                        0xFFFF4500,
                        0xFF7890A8,
                        0xFF2EBD6E,
                        0xFFE5A93C,
                        0xFFA8A8A4,
                        0xFF8E8E93,
                        0xFF9A86A4)));

        list.add(new Pack(
                PACK_OP_1_FIELD,
                "OP-1 Field",
                "OP-1 FIELD",
                MODE_LIGHT,
                PACK_OP_XY,
                0xFFECEBE6, // canvas
                0xFFE2E0D9, // panel
                0xFFF6F5F1, // elevated
                0xFFC7C5BC, // hairline
                0xFFD4D1C7, // selection
                0xFF1A1A19, // inkPrimary
                0xFF54534F, // inkMuted
                0xFF6E6D68, // inkSubtle
                0xFFF6F5F1, // inkInverse
                0xFFD93B00, // accentPrimary
                0xFF3D5B78, // accentSecondary
                0xFF1B7D48, // accentTertiary
                0xFF1B7D48, // ok
                0xFF996600, // warn
                0xFFB82D29, // err
                PATTERN_ETCHED_GRID,
                hostMap(
                        0xFFC83700,
                        0xFF3B5975,
                        0xFF187542,
                        0xFF8F5D00,
                        0xFF52524E,
                        0xFF5A5A60,
                        0xFF6B5278)));

        list.add(new Pack(
                PACK_BRAUN_TP1,
                "Braun TP1",
                "BRAUN TP1",
                MODE_DARK,
                PACK_OP_1_FIELD,
                0xFF141413, // canvas
                0xFF1C1C1A, // panel
                0xFF262623, // elevated
                0xFF343430, // hairline
                0xFF302E29, // selection
                0xFFEFECE4, // inkPrimary
                0xFFABA79D, // inkMuted
                0xFF757168, // inkSubtle
                0xFF141413, // inkInverse
                0xFFE5A93C, // accentPrimary
                0xFF8BA9C2, // accentSecondary
                0xFF4CAF78, // accentTertiary
                0xFF4CAF78, // ok
                0xFFE5A93C, // warn
                0xFFD9534F, // err
                PATTERN_MICRO_GRID,
                hostMap(
                        0xFFFF662E,
                        0xFF8BA9C2,
                        0xFF4CAF78,
                        0xFFE5A93C,
                        0xFFB8B4A8,
                        0xFF949490,
                        0xFFB49CC0)));

        list.add(new Pack(
                PACK_E_INK_FOCUS,
                "E-Ink Focus",
                "E-INK",
                MODE_LIGHT,
                PACK_OP_XY,
                0xFFF7F6F2, // canvas
                0xFFECEBE5, // panel
                0xFFFFFFFF, // elevated
                0xFFCECDC5, // hairline
                0xFFDCDAD1, // selection
                0xFF111111, // inkPrimary
                0xFF4A4A46, // inkMuted
                0xFF666660, // inkSubtle
                0xFFF7F6F2, // inkInverse
                0xFF111111, // accentPrimary
                0xFF3D3D3A, // accentSecondary
                0xFF2F5D46, // accentTertiary
                0xFF246A44, // ok
                0xFF8A5A00, // warn
                0xFFA82420, // err
                PATTERN_PAPER_FIDUCIALS,
                hostMap(
                        0xFFA82E00,
                        0xFF354F68,
                        0xFF1E663E,
                        0xFF7D5200,
                        0xFF474744,
                        0xFF525256,
                        0xFF5F496B)));

        list.add(new Pack(
                PACK_KANAGAWA,
                "Kanagawa",
                "KANAGAWA",
                MODE_DARK,
                PACK_OP_1_FIELD,
                0xFF1F1F28, // canvas
                0xFF16161D, // panel
                0xFF2A2A37, // elevated
                0xFF363646, // hairline
                0xFF2D4F67, // selection
                0xFFDCD7BA, // inkPrimary
                0xFFA6A69C, // inkMuted
                0xFF727169, // inkSubtle
                0xFF16161D, // inkInverse
                0xFF7E9CD8, // accentPrimary
                0xFF957FB8, // accentSecondary
                0xFF98BB6C, // accentTertiary
                0xFF98BB6C, // ok
                0xFFE6C384, // warn
                0xFFE82424, // err
                PATTERN_MICRO_GRID,
                hostMap(
                        0xFFFF5D62,
                        0xFF7E9CD8,
                        0xFF98BB6C,
                        0xFFE6C384,
                        0xFFC8C093,
                        0xFF9CABCA,
                        0xFF957FB8)));

        list.add(new Pack(
                PACK_TOKYO_NIGHT,
                "Tokyo Night",
                "TOKYO",
                MODE_DARK,
                PACK_OP_1_FIELD,
                0xFF1A1B26, // canvas
                0xFF16161E, // panel
                0xFF24283B, // elevated
                0xFF3B4261, // hairline
                0xFF33467C, // selection
                0xFFC0CAF5, // inkPrimary
                0xFF9AA5CE, // inkMuted
                0xFF565F89, // inkSubtle
                0xFF16161E, // inkInverse
                0xFF7AA2F7, // accentPrimary
                0xFFBB9AF7, // accentSecondary
                0xFF9ECE6A, // accentTertiary
                0xFF9ECE6A, // ok
                0xFFE0AF68, // warn
                0xFFF7768E, // err
                PATTERN_MICRO_GRID,
                hostMap(
                        0xFFFF9E64,
                        0xFF7AA2F7,
                        0xFF9ECE6A,
                        0xFFE0AF68,
                        0xFFA9B1D6,
                        0xFF73DACA,
                        0xFFBB9AF7)));

        PACKS = Collections.unmodifiableList(list);
        Map<String, Pack> map = new LinkedHashMap<>();
        for (Pack p : PACKS) {
            map.put(p.id, p);
        }
        PACKS_BY_ID = Collections.unmodifiableMap(map);
    }

    private ThemePackRegistry() {}

    private static Map<String, Integer> hostMap(
            int brittonDesktop,
            int node3,
            int node1,
            int node2,
            int brittonAir,
            int instantfillVm,
            int cproofBrittonr) {
        Map<String, Integer> map = new LinkedHashMap<>();
        map.put("workstation", brittonDesktop);
        map.put("node3", node3);
        map.put("node1", node1);
        map.put("node2", node2);
        map.put("britton-air", brittonAir);
        map.put("instantfill-vm", instantfillVm);
        map.put("cproof-brittonr", cproofBrittonr);
        return map;
    }

    public static List<Pack> allPacks() {
        return PACKS;
    }

    public static List<String> allPackIds() {
        List<String> ids = new ArrayList<>(PACKS.size());
        for (Pack p : PACKS) {
            ids.add(p.id);
        }
        return Collections.unmodifiableList(ids);
    }

    public static boolean isValidPackId(String packId) {
        if (packId == null) return false;
        return PACKS_BY_ID.containsKey(packId.trim().toLowerCase(Locale.US));
    }

    public static Pack resolve(String packId) {
        if (packId != null) {
            Pack found = PACKS_BY_ID.get(packId.trim().toLowerCase(Locale.US));
            if (found != null) {
                return found;
            }
        }
        return PACKS.get(0);
    }

    public static Pack cycleNext(String packId) {
        Pack current = resolve(packId);
        int idx = PACKS.indexOf(current);
        if (idx < 0) {
            return PACKS.get(0);
        }
        return PACKS.get((idx + 1) % PACKS.size());
    }

    public static int hostColor(String hostName) {
        return resolve(PACK_OP_XY).hostColor(hostName);
    }

    public static int hostColor(String packId, String hostName) {
        return resolve(packId).hostColor(hostName);
    }

    public static String canonicalHostKey(String hostName) {
        if (hostName == null) return null;
        String raw = hostName.trim().toLowerCase(Locale.US);
        if (raw.isEmpty()) return null;
        if (raw.endsWith(".local")) {
            raw = raw.substring(0, raw.length() - ".local".length());
        }
        if ("bd".equals(raw) || raw.contains("workstation")) return "workstation";
        if ("a3".equals(raw) || raw.startsWith("node3")) return "node3";
        if ("a1".equals(raw) || raw.startsWith("node1")) return "node1";
        if ("a2".equals(raw) || raw.startsWith("node2")) return "node2";
        if ("air".equals(raw) || raw.contains("britton-air") || raw.contains("macbook-air")) return "britton-air";
        if ("if".equals(raw) || "vm".equals(raw) || raw.contains("instantfill")) return "instantfill-vm";
        if ("cproof".equals(raw) || raw.contains("cproof-brittonr")) return "cproof-brittonr";
        return raw;
    }

    public static String normalizeDensity(String density) {
        if (density == null) return DENSITY_STUDIO;
        String norm = density.trim().toLowerCase(Locale.US);
        switch (norm) {
            case DENSITY_COMPACT:
            case DENSITY_STUDIO:
            case DENSITY_ZEN:
                return norm;
            default:
                return DENSITY_STUDIO;
        }
    }

    public static String normalizeShader(String shader) {
        if (shader == null) return SHADER_NONE;
        String norm = shader.trim().toLowerCase(Locale.US);
        switch (norm) {
            case SHADER_NONE:
            case SHADER_SUBTLE_GRAIN:
            case SHADER_CRT_LOTTES:
                return norm;
            default:
                return SHADER_NONE;
        }
    }

    public static String normalizeMode(String mode, Pack fallbackPack) {
        if (mode != null) {
            String norm = mode.trim().toLowerCase(Locale.US);
            if (MODE_DARK.equals(norm) || MODE_LIGHT.equals(norm)) {
                return norm;
            }
        }
        return fallbackPack != null ? fallbackPack.mode : MODE_DARK;
    }

    /**
     * Normalizes epoch timestamps to Unix seconds so desktop (seconds) and Android
     * callers (seconds or ms) always compare on the same scale.
     */
    public static long normalizeEpochSeconds(long rawTs) {
        if (rawTs <= 0L) return 0L;
        if (rawTs > 10_000_000_000L) {
            return rawTs / 1000L;
        }
        return rawTs;
    }

    /**
     * WCAG 2.1 relative luminance for an ARGB color int (alpha ignored).
     */
    public static double relativeLuminance(int argb) {
        double r = linearizeChannel(((argb >> 16) & 0xFF) / 255.0);
        double g = linearizeChannel(((argb >> 8) & 0xFF) / 255.0);
        double b = linearizeChannel((argb & 0xFF) / 255.0);
        return (0.2126 * r) + (0.7152 * g) + (0.0722 * b);
    }

    private static double linearizeChannel(double c) {
        return (c <= 0.03928) ? (c / 12.92) : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /**
     * WCAG 2.1 contrast ratio between foreground and background ARGB ints (range 1.0..21.0).
     */
    public static double contrastRatio(int fg, int bg) {
        double l1 = relativeLuminance(fg);
        double l2 = relativeLuminance(bg);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05) / (darker + 0.05);
    }

    public static int withAlpha(int argb, int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        return (clamped << 24) | (argb & 0x00FFFFFF);
    }

    public static int blendArgb(int base, int overlay, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        float inv = 1f - t;
        int br = (base >> 16) & 0xFF;
        int bg = (base >> 8) & 0xFF;
        int bb = base & 0xFF;
        int or = (overlay >> 16) & 0xFF;
        int og = (overlay >> 8) & 0xFF;
        int ob = overlay & 0xFF;
        int r = Math.round((br * inv) + (or * t));
        int g = Math.round((bg * inv) + (og * t));
        int b = Math.round((bb * inv) + (ob * t));
        return 0xFF000000 | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }
}
