import ch.onixresearch.rexbridge.FleetModels;
import ch.onixresearch.rexbridge.ThemePackRegistry;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java unit tests for ThemePackRegistry (6 canonical hardware packs, 100% desktop
 * design-tokens.ncl hex parity, WCAG contrast contracts, hostSpaces) and desktop
 * /api/status theme JSON parsing + updated_at conflict resolution.
 */
public final class ThemePackRegistryTest {

    private int passed = 0;
    private int failed = 0;

    public static void main(String[] args) {
        ThemePackRegistryTest suite = new ThemePackRegistryTest();
        suite.runAll();
        System.out.println("{\"suite\":\"theme-pack-registry\",\"passed\":" + suite.passed
                + ",\"failed\":" + suite.failed + "}");
        if (suite.failed > 0) {
            System.exit(1);
        }
    }

    @FunctionalInterface
    private interface TestCase {
        void run() throws Exception;
    }

    private void runTest(String name, TestCase body) {
        try {
            body.run();
            passed++;
            System.out.println("PASS " + name);
        } catch (Throwable t) {
            failed++;
            String msg = t.getMessage();
            if (msg == null || msg.isEmpty()) {
                msg = t.getClass().getName();
            }
            System.out.println("FAIL " + name + ": " + msg.replace('\n', ' '));
        }
    }

    private void runAll() {
        runTest("theme.all_six_packs_and_hex_parity", this::testAllSixPacksAndHexParity);
        runTest("theme.resolve_cycle_and_host_colors", this::testResolveCycleAndHostColors);
        runTest("theme.wcag_contrast_all_six_packs", this::testWcagContrastAllSixPacks);
        runTest("theme.desktop_status_json_parsing", this::testDesktopStatusJsonParsing);
        runTest("theme.updated_at_conflict_resolution", this::testUpdatedAtConflictResolution);
    }

    private void testAllSixPacksAndHexParity() {
        List<ThemePackRegistry.Pack> packs = ThemePackRegistry.allPacks();
        assertEquals("total pack count", 6, packs.size());

        List<String> expectedIds = Arrays.asList(
                "op-xy", "op-1-field", "braun-tp1", "e-ink-focus", "kanagawa", "tokyo-night"
        );
        assertEquals("ordered pack ids", expectedIds, ThemePackRegistry.allPackIds());

        // 1. op-xy
        ThemePackRegistry.Pack opxy = ThemePackRegistry.resolve("op-xy");
        assertPackTokens(opxy, "dark", "braun-grille",
                0xFF000000, 0xFF0E0E0E, 0xFF1A1A1A, 0xFF262626, 0xFF242424,
                0xFFF2F1ED, 0xFFA8A8A4, 0xFF6B6B68, 0xFF0A0A0A,
                0xFFFF4500, 0xFF7890A8, 0xFF2EBD6E, 0xFF2EBD6E, 0xFFE5A93C, 0xFFD9534F);
        assertPackHosts(opxy,
                0xFFFF4500, 0xFF7890A8, 0xFF2EBD6E, 0xFFE5A93C, 0xFFA8A8A4, 0xFF8E8E93, 0xFF9A86A4);

        // 2. op-1-field
        ThemePackRegistry.Pack op1 = ThemePackRegistry.resolve("op-1-field");
        assertPackTokens(op1, "light", "etched-grid",
                0xFFECEBE6, 0xFFE2E0D9, 0xFFF6F5F1, 0xFFC7C5BC, 0xFFD4D1C7,
                0xFF1A1A19, 0xFF54534F, 0xFF6E6D68, 0xFFF6F5F1,
                0xFFD93B00, 0xFF3D5B78, 0xFF1B7D48, 0xFF1B7D48, 0xFF996600, 0xFFB82D29);
        assertPackHosts(op1,
                0xFFC83700, 0xFF3B5975, 0xFF187542, 0xFF8F5D00, 0xFF52524E, 0xFF5A5A60, 0xFF6B5278);

        // 3. braun-tp1
        ThemePackRegistry.Pack braun = ThemePackRegistry.resolve("braun-tp1");
        assertPackTokens(braun, "dark", "micro-grid",
                0xFF141413, 0xFF1C1C1A, 0xFF262623, 0xFF343430, 0xFF302E29,
                0xFFEFECE4, 0xFFABA79D, 0xFF757168, 0xFF141413,
                0xFFE5A93C, 0xFF8BA9C2, 0xFF4CAF78, 0xFF4CAF78, 0xFFE5A93C, 0xFFD9534F);
        assertPackHosts(braun,
                0xFFFF662E, 0xFF8BA9C2, 0xFF4CAF78, 0xFFE5A93C, 0xFFB8B4A8, 0xFF949490, 0xFFB49CC0);

        // 4. e-ink-focus
        ThemePackRegistry.Pack eink = ThemePackRegistry.resolve("e-ink-focus");
        assertPackTokens(eink, "light", "paper-fiducials",
                0xFFF7F6F2, 0xFFECEBE5, 0xFFFFFFFF, 0xFFCECDC5, 0xFFDCDAD1,
                0xFF111111, 0xFF4A4A46, 0xFF666660, 0xFFF7F6F2,
                0xFF111111, 0xFF3D3D3A, 0xFF2F5D46, 0xFF246A44, 0xFF8A5A00, 0xFFA82420);
        assertPackHosts(eink,
                0xFFA82E00, 0xFF354F68, 0xFF1E663E, 0xFF7D5200, 0xFF474744, 0xFF525256, 0xFF5F496B);

        // 5. kanagawa
        ThemePackRegistry.Pack kana = ThemePackRegistry.resolve("kanagawa");
        assertPackTokens(kana, "dark", "micro-grid",
                0xFF1F1F28, 0xFF16161D, 0xFF2A2A37, 0xFF363646, 0xFF2D4F67,
                0xFFDCD7BA, 0xFFA6A69C, 0xFF727169, 0xFF16161D,
                0xFF7E9CD8, 0xFF957FB8, 0xFF98BB6C, 0xFF98BB6C, 0xFFE6C384, 0xFFE82424);
        assertPackHosts(kana,
                0xFFFF5D62, 0xFF7E9CD8, 0xFF98BB6C, 0xFFE6C384, 0xFFC8C093, 0xFF9CABCA, 0xFF957FB8);

        // 6. tokyo-night
        ThemePackRegistry.Pack tokyo = ThemePackRegistry.resolve("tokyo-night");
        assertPackTokens(tokyo, "dark", "micro-grid",
                0xFF1A1B26, 0xFF16161E, 0xFF24283B, 0xFF3B4261, 0xFF33467C,
                0xFFC0CAF5, 0xFF9AA5CE, 0xFF565F89, 0xFF16161E,
                0xFF7AA2F7, 0xFFBB9AF7, 0xFF9ECE6A, 0xFF9ECE6A, 0xFFE0AF68, 0xFFF7768E);
        assertPackHosts(tokyo,
                0xFFFF9E64, 0xFF7AA2F7, 0xFF9ECE6A, 0xFFE0AF68, 0xFFA9B1D6, 0xFF73DACA, 0xFFBB9AF7);
    }

    private void testResolveCycleAndHostColors() {
        assertEquals("null resolves to op-xy", "op-xy", ThemePackRegistry.resolve(null).id);
        assertEquals("empty resolves to op-xy", "op-xy", ThemePackRegistry.resolve("   ").id);
        assertEquals("unknown resolves to op-xy", "op-xy", ThemePackRegistry.resolve("unknown-pack").id);
        assertEquals("case-insensitive resolve", "op-1-field", ThemePackRegistry.resolve(" OP-1-FIELD ").id);
        assertTrue("isValidPackId accepts kanagawa", ThemePackRegistry.isValidPackId("kanagawa"));
        assertTrue("isValidPackId rejects invalid", !ThemePackRegistry.isValidPackId("cyberpunk-neon"));

        // Full 6-step cycle wraps back to op-xy
        String cur = "op-xy";
        String[] expectedCycle = new String[] {
                "op-1-field", "braun-tp1", "e-ink-focus", "kanagawa", "tokyo-night", "op-xy"
        };
        for (String expected : expectedCycle) {
            cur = ThemePackRegistry.cycleNext(cur).id;
            assertEquals("cycleNext step", expected, cur);
        }

        // Canonical host names & short slugs resolve accurately
        assertEquals("default hostColor bd", 0xFFFF4500, ThemePackRegistry.hostColor("bd"));
        assertEquals("default hostColor workstation", 0xFFFF4500, ThemePackRegistry.hostColor("workstation"));
        assertEquals("default hostColor a3", 0xFF7890A8, ThemePackRegistry.hostColor("a3"));
        assertEquals("default hostColor cproof", 0xFF9A86A4, ThemePackRegistry.hostColor("cproof-brittonr"));
        assertEquals("tokyo-night hostColor bd", 0xFFFF9E64, ThemePackRegistry.hostColor("tokyo-night", "bd"));
        assertEquals("op-1-field hostColor a1", 0xFF187542, ThemePackRegistry.hostColor("op-1-field", "a1"));
        assertEquals("e-ink-focus hostColor if", 0xFF525256, ThemePackRegistry.hostColor("e-ink-focus", "instantfill-vm"));
    }

    private void testWcagContrastAllSixPacks() {
        for (ThemePackRegistry.Pack pack : ThemePackRegistry.allPacks()) {
            double inkPrimaryRatio = ThemePackRegistry.contrastRatio(pack.inkPrimary, pack.surfaceCanvas);
            assertTrue(pack.id + " inkPrimary on canvas contrast " + fmt(inkPrimaryRatio) + " < 7.0",
                    inkPrimaryRatio >= 7.0);

            double inkMutedRatio = ThemePackRegistry.contrastRatio(pack.inkMuted, pack.surfaceCanvas);
            assertTrue(pack.id + " inkMuted on canvas contrast " + fmt(inkMutedRatio) + " < 4.5",
                    inkMutedRatio >= 4.5);

            double accentPrimaryRatio = ThemePackRegistry.contrastRatio(pack.accentPrimary, pack.surfaceCanvas);
            assertTrue(pack.id + " accentPrimary on canvas contrast " + fmt(accentPrimaryRatio) + " < 3.5",
                    accentPrimaryRatio >= 3.5);

            assertEquals(pack.id + " must have all 7 canonical hostSpaces",
                    7, pack.hostSpaces.size());

            for (String hostName : ThemePackRegistry.CANONICAL_HOST_NAMES) {
                Integer hostCol = pack.hostSpaces.get(hostName);
                assertTrue(pack.id + " missing hostSpace " + hostName, hostCol != null);
                double hostRatio = ThemePackRegistry.contrastRatio(hostCol, pack.surfacePanel);
                assertTrue(pack.id + " hostSpace " + hostName + " on panel contrast "
                                + fmt(hostRatio) + " < 3.0",
                        hostRatio >= 3.0);
            }
        }
    }

    private void testDesktopStatusJsonParsing() {
        String statusPayload = "{\n"
                + "  \"tailnet_url\": \"https://workstation.example.ts.net:7444\",\n"
                + "  \"attention_count\": 1,\n"
                + "  \"hosts\": [{\"name\": \"workstation\", \"reachable\": true}],\n"
                + "  \"sessions\": [{\"host\": \"node3\", \"id\": \"s1\", \"label\": \"onix-core\", \"status\": \"working\"}],\n"
                + "  \"theme\": {\n"
                + "    \"pack\": \"op-1-field\",\n"
                + "    \"mode\": \"light\",\n"
                + "    \"density\": \"compact\",\n"
                + "    \"shader\": \"subtle-grain\",\n"
                + "    \"source\": \"desktop\",\n"
                + "    \"updated_at\": 1796832860\n"
                + "  }\n"
                + "}";

        FleetModels.ThemeState parsed = FleetModels.ThemeState.parseThemeFromJson(statusPayload);
        assertTrue("parsed theme must be non-null", parsed != null);
        assertEquals("parsed pack", "op-1-field", parsed.pack);
        assertEquals("parsed mode", "light", parsed.mode);
        assertEquals("parsed density", "compact", parsed.density);
        assertEquals("parsed shader", "subtle-grain", parsed.shader);
        assertEquals("parsed source", "desktop", parsed.source);
        assertEquals("parsed updated_at", 1796832860L, parsed.updatedAt);

        // Bare /api/theme response
        String bareThemeJson = "{\"pack\":\"tokyo-night\",\"mode\":\"dark\",\"density\":\"zen\","
                + "\"shader\":\"none\",\"source\":\"pixel\",\"updated_at\":1796833000,"
                + "\"available_packs\":[\"op-xy\",\"tokyo-night\"]}";
        FleetModels.ThemeState bare = FleetModels.ThemeState.parseThemeFromJson(bareThemeJson);
        assertTrue("bare theme must parse", bare != null);
        assertEquals("bare pack", "tokyo-night", bare.pack);
        assertEquals("bare density", "zen", bare.density);
        assertEquals("bare updated_at", 1796833000L, bare.updatedAt);

        // Missing or invalid theme object returns null safely
        assertTrue("status without theme returns null",
                FleetModels.ThemeState.parseThemeFromJson("{\"hosts\":[],\"sessions\":[]}") == null);
        assertTrue("status with invalid pack returns null",
                FleetModels.ThemeState.parseThemeFromJson("{\"theme\":{\"pack\":\"invalid-pack\",\"updated_at\":999}}") == null);
    }

    private void testUpdatedAtConflictResolution() {
        FleetModels.ThemeState remoteNewer = new FleetModels.ThemeState(
                "kanagawa", "dark", "studio", "none", "desktop", 1796832900L);
        FleetModels.ThemeState remoteEqual = new FleetModels.ThemeState(
                "kanagawa", "dark", "studio", "none", "desktop", 1796832860L);
        FleetModels.ThemeState remoteOlder = new FleetModels.ThemeState(
                "braun-tp1", "dark", "studio", "none", "desktop", 1796832800L);
        FleetModels.ThemeState remoteDefaultZero = new FleetModels.ThemeState(
                "op-xy", "dark", "studio", "none", "default", 0L);

        long localTs = 1796832860L;

        assertTrue("newer remote must apply when sync enabled",
                FleetModels.ThemeState.shouldApplyRemote(remoteNewer, localTs, true));
        assertTrue("equal remote timestamp must not re-apply",
                !FleetModels.ThemeState.shouldApplyRemote(remoteEqual, localTs, true));
        assertTrue("older remote timestamp must not overwrite local",
                !FleetModels.ThemeState.shouldApplyRemote(remoteOlder, localTs, true));
        assertTrue("zero default timestamp must not clobber local",
                !FleetModels.ThemeState.shouldApplyRemote(remoteDefaultZero, 0L, true));
        assertTrue("newer remote must be ignored when sync disabled",
                !FleetModels.ThemeState.shouldApplyRemote(remoteNewer, localTs, false));

        // Epoch ms vs seconds normalization safeguard
        assertEquals("ms normalized to seconds", 1796832860L,
                ThemePackRegistry.normalizeEpochSeconds(1796832860000L));
        assertTrue("newer remote in seconds beats older local stored as ms",
                FleetModels.ThemeState.shouldApplyRemote(remoteNewer, 1796832860000L, true));
    }

    private static void assertPackTokens(
            ThemePackRegistry.Pack p,
            String mode,
            String pattern,
            int canvas, int panel, int elevated, int hairline, int selection,
            int inkPrimary, int inkMuted, int inkSubtle, int inkInverse,
            int accentPrimary, int accentSecondary, int accentTertiary,
            int ok, int warn, int err) {
        assertEquals(p.id + " mode", mode, p.mode);
        assertEquals(p.id + " wallpaperPattern", pattern, p.wallpaperPattern);
        assertHex(p.id + " canvas", canvas, p.surfaceCanvas);
        assertHex(p.id + " panel", panel, p.surfacePanel);
        assertHex(p.id + " elevated", elevated, p.surfaceElevated);
        assertHex(p.id + " hairline", hairline, p.hairline);
        assertHex(p.id + " selection", selection, p.selection);
        assertHex(p.id + " inkPrimary", inkPrimary, p.inkPrimary);
        assertHex(p.id + " inkMuted", inkMuted, p.inkMuted);
        assertHex(p.id + " inkSubtle", inkSubtle, p.inkSubtle);
        assertHex(p.id + " inkInverse", inkInverse, p.inkInverse);
        assertHex(p.id + " accentPrimary", accentPrimary, p.accentPrimary);
        assertHex(p.id + " accentSecondary", accentSecondary, p.accentSecondary);
        assertHex(p.id + " accentTertiary", accentTertiary, p.accentTertiary);
        assertHex(p.id + " ok", ok, p.ok);
        assertHex(p.id + " warn", warn, p.warn);
        assertHex(p.id + " err", err, p.err);
    }

    private static void assertPackHosts(
            ThemePackRegistry.Pack p,
            int bd, int a3, int a1, int a2, int air, int ifVm, int cproof) {
        assertHex(p.id + " workstation", bd, p.hostColor("workstation"));
        assertHex(p.id + " node3", a3, p.hostColor("node3"));
        assertHex(p.id + " node1", a1, p.hostColor("node1"));
        assertHex(p.id + " node2", a2, p.hostColor("node2"));
        assertHex(p.id + " britton-air", air, p.hostColor("britton-air"));
        assertHex(p.id + " instantfill-vm", ifVm, p.hostColor("instantfill-vm"));
        assertHex(p.id + " cproof-brittonr", cproof, p.hostColor("cproof-brittonr"));
    }

    private static void assertHex(String label, int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError(label + ": expected "
                    + String.format(Locale.US, "#%08X", expected)
                    + " but was "
                    + String.format(Locale.US, "#%08X", actual));
        }
    }

    private static String fmt(double v) {
        return String.format(Locale.US, "%.2f", v);
    }

    private static void assertTrue(String message, boolean condition) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertEquals(String label, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }
}
