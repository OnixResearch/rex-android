import ch.onixresearch.rexbridge.AirPlayBridge;
import ch.onixresearch.rexbridge.BridgePrefs;
import ch.onixresearch.rexbridge.ContinuityClient;
import ch.onixresearch.rexbridge.ProcessTextActivity;
import ch.onixresearch.rexbridge.SpotlightEngine;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Zero-dependency pure-Java unit, layout, and OP-XY design-system contract runner
 * for OnixResearch/rex-android. Executes directly on host JDK 17+ against compiled
 * application classes without triggering android.jar stub methods.
 */
public final class RexBridgeTestRunner {

    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";
    private static final long AGENTS_MD_MAX_BYTES = 22_000L;

    private static final List<String> RETIRED_HEXES = Arrays.asList(
            "0B0B0D", "141417", "18181C", "1C1C21", "2E2E36", "34343E",
            "00B4D8", "00C2FF", "06B6D4", "A855F7"
    );

    private static final Pattern RETIRED_HEX_PATTERN = Pattern.compile(
            "(?i)(?:0B0B0D|141417|18181C|1C1C21|2E2E36|34343E|00B4D8|00C2FF|06B6D4|A855F7)"
    );

    private static final Pattern DP_DIMEN_PATTERN = Pattern.compile("^([0-9]+(?:\\.[0-9]+)?)dp$");
    private static final List<String> EXPECTED_OPXY_ANSI_16 = Arrays.asList(
            "0xFF141414", "0xFFD9534F", "0xFF4CAF78", "0xFFE0A84B",
            "0xFF6F8FA8", "0xFFB08498", "0xFF6CA39E", "0xFFD8D6D0",
            "0xFF555553", "0xFFFF4500", "0xFF2EBD6E", "0xFFE5A93C",
            "0xFF8BA9C2", "0xFFC49BB0", "0xFF88BCB6", "0xFFF2F1ED"
    );

    private static final Pattern XML_COMMENT_PATTERN = Pattern.compile("<!--.*?-->", Pattern.DOTALL);

    private int passed = 0;
    private int failed = 0;
    private final Path repoRoot;
    private Path visualAuditWorkDir;
    private Path visualAuditClassesDir;

    private RexBridgeTestRunner(Path repoRoot) {
        this.repoRoot = repoRoot;
    }

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        Path root = args.length > 0 ? Paths.get(args[0]) : Paths.get(".");
        RexBridgeTestRunner runner = new RexBridgeTestRunner(root.toAbsolutePath().normalize());
        runner.runAll();
        System.out.println("{\"suite\":\"rex-bridge-tests\",\"passed\":" + runner.passed
                + ",\"failed\":" + runner.failed + "}");
        if (runner.failed > 0) {
            System.exit(1);
        }
    }

    @FunctionalInterface
    private interface TestBody {
        void run() throws Exception;
    }

    private void test(String name, TestBody body) {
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
        // Test Group 1: SpotlightEngine pure logic
        test("spotlight.calc.arithmetic", this::testSpotlightArithmetic);
        test("spotlight.calc.hex_binary_base", this::testSpotlightBaseConversions);
        test("spotlight.calc.unit_conversions", this::testSpotlightUnitConversions);
        test("spotlight.fuzzy_score", this::testSpotlightFuzzyScore);
        test("spotlight.quick_actions.all_12", this::testSpotlightQuickActionsAll12);

        // Test Group 2: Continuity & AirPlay contracts
        test("continuity.otp.positive_formats", this::testContinuityOtpPositive);
        test("continuity.otp.negative_false_positives", this::testContinuityOtpNegative);
        test("continuity.target_host_candidates_and_share_mime",
                this::testContinuityTargetHostCandidatesAndShareMime);
        test("airplay.endpoint_constants", this::testAirPlayEndpointConstants);

        // Test Group 3: OP-XY design-system & anti-slop contracts
        test("design.no_decorative_slashes", this::testNoDecorativeSlashes);
        test("design.no_retired_mud_or_neon_hexes", this::testNoRetiredHexes);
        test("design.colors_locked_base_and_v34", this::testColorsLockedBaseAndV34);
        test("design.agents_md_size_ratchet", this::testAgentsMdSizeRatchet);
        test("design.wcag_contrast_base_surfaces", this::testWcagContrastBaseSurfaces);
        test("design.wcag_contrast_secondary_and_trigger", this::testWcagContrastSecondaryAndTrigger);
        test("design.wcag_contrast_v34_tokens", this::testWcagContrastV34Tokens);
        test("design.op1_encoder_host_accents", this::testOp1EncoderHostAccents);

        // Test Group 4: AndroidManifest, touch-target & XML layout regression guards
        test("manifest.required_components", this::testManifestRequiredComponents);
        test("layout.session_smart_chips_outside_primary_pane", this::testSessionSmartChipsPlacement);
        test("layout.session_keybar_layer_and_fill_viewport", this::testSessionKeybarContract);
        test("layout.launcher_wallpaper_and_header_actions", this::testLauncherLayoutContract);
        test("layout.touch_targets_launcher_circular", this::testTouchTargetsLauncherCircular);
        test("layout.touch_targets_session_circular", this::testTouchTargetsSessionCircular);
        test("layout.session_keybar_row_ordering", this::testSessionKeybarRowOrdering);
        test("source.session_edge_to_edge_consumes_insets", this::testSessionEdgeToEdgeConsumesInsets);

        // Test Group 5: Legacy slop & hardware fidelity regression guards
        test("regression.launcher_widget_host_contracts", this::testLauncherWidgetHostContracts);
        test("regression.no_bevel_layer_list_drawables", this::testNoBevelLayerListDrawables);
        test("regression.ghostty_ime_and_opxy_ansi16", this::testGhosttyImeAndOpxyAnsi16);

        // Test Group 6: Folded/Unfolded Dual-Pane & PixelVisualAudit Self-Tests
        try {
            test("layout.launcher_folded_and_unfolded_dual_pane",
                    this::testLauncherFoldedAndUnfoldedDualPane);
            test("layout.session_fold_dual_pane_and_tabletop",
                    this::testSessionFoldDualPaneAndTabletop);
            test("source.launcher_wires_wallpaper_airplay_continuity_fonts",
                    this::testLauncherWiresWallpaperAirPlayContinuityFonts);
            test("visual_audit.valid_synthetic_xml_and_oled_png_pass",
                    this::testVisualAuditValidSyntheticPass);
            test("visual_audit.fails_on_clipped_button",
                    this::testVisualAuditFailsOnClippedButton);
            test("visual_audit.fails_on_generalized_pairwise_sibling_overlap",
                    this::testVisualAuditFailsOnPairwiseSiblingOverlap);
            test("visual_audit.fails_on_undersized_touch_target",
                    this::testVisualAuditFailsOnUndersizedTouchTarget);
            test("visual_audit.fails_on_misaligned_dock",
                    this::testVisualAuditFailsOnMisalignedDock);
            test("visual_audit.fails_on_blank_and_washout_oled_png",
                    this::testVisualAuditFailsOnBlankAndWashoutPng);
        } finally {
            cleanupVisualAuditWorkDir();
        }

        // Test Group 7: Multi-Pack Hardware Theming & Live Desktop Sync
        test("theme.pack_registry_and_sync_suite", this::testThemePackRegistrySuite);

        // Test Group 8: Ordered Resize Coalescer & Cover-Screen Fit Math
        test("resize.coalescer_and_fit_suite", this::testResizeCoalescerSuite);
    }

    // -------------------------------------------------------------------------
    // Group 1: SpotlightEngine pure logic
    // -------------------------------------------------------------------------

    private void testSpotlightArithmetic() {
        SpotlightEngine.Result r1 = SpotlightEngine.evaluateExpression("2 + 2 * 3");
        assertCalcResult("2 + 2 * 3", r1, "8", "8");

        SpotlightEngine.Result r2 = SpotlightEngine.evaluateExpression("(10 - 4) / 2");
        assertCalcResult("(10 - 4) / 2", r2, "3", "3");

        SpotlightEngine.Result r3 = SpotlightEngine.evaluateExpression("2 ^ 10");
        assertCalcResult("2 ^ 10", r3, "1024", "1024");

        SpotlightEngine.Result r4 = SpotlightEngine.evaluateExpression("sqrt(144) + abs(-5)");
        assertCalcResult("sqrt(144) + abs(-5)", r4, "17", "17");

        SpotlightEngine.Result divZero = SpotlightEngine.evaluateExpression("1 / 0");
        assertNull("1 / 0 must return null (not Infinity/NaN)", divZero);

        SpotlightEngine.Result bareNum = SpotlightEngine.evaluateExpression("42");
        assertNull("Bare literal '42' without computation should return null", bareNum);
    }

    private void testSpotlightBaseConversions() {
        SpotlightEngine.Result hexLit = SpotlightEngine.evaluateExpression("0xff");
        assertCalcResult("0xff", hexLit, "255", "255");

        SpotlightEngine.Result binLit = SpotlightEngine.evaluateExpression("0b101010");
        assertCalcResult("0b101010", binLit, "42", "42");

        SpotlightEngine.Result toHex = SpotlightEngine.evaluateExpression("255 to hex");
        assertCalcResult("255 to hex", toHex, "0xFF", "0xFF");

        SpotlightEngine.Result toBin = SpotlightEngine.evaluateExpression("42 in bin");
        assertCalcResult("42 in bin", toBin, "0b101010", "0b101010");

        SpotlightEngine.Result toDec = SpotlightEngine.evaluateExpression("0x2A to dec");
        assertCalcResult("0x2A to dec", toDec, "42", "42");
    }

    private void testSpotlightUnitConversions() {
        SpotlightEngine.Result cToF = SpotlightEngine.evaluateExpression("100 c to f");
        assertCalcResult("100 c to f", cToF, "212 °F", "212");

        SpotlightEngine.Result fToC = SpotlightEngine.evaluateExpression("32 f to c");
        assertCalcResult("32 f to c", fToC, "0 °C", "0");

        SpotlightEngine.Result gibToMib = SpotlightEngine.evaluateExpression("1 gib to mib");
        assertCalcResult("1 gib to mib", gibToMib, "1024 MiB", "1024");

        SpotlightEngine.Result gToKg = SpotlightEngine.evaluateExpression("1000 g to kg");
        assertCalcResult("1000 g to kg", gToKg, "1 kg", "1");

        SpotlightEngine.Result kmToMi = SpotlightEngine.evaluateExpression("10 km to mi");
        assertCalcResult("10 km to mi", kmToMi, "6.213712 mi", "6.213712");
    }

    private void testSpotlightFuzzyScore() {
        assertEquals("exact score", 1000, SpotlightEngine.fuzzyScore("airplay", "AirPlay"));
        assertEquals("prefix score", 850, SpotlightEngine.fuzzyScore("air", "AirPlay"));
        assertEquals("acronym score", 700, SpotlightEngine.fuzzyScore("as", "AirPlay Server"));
        assertEquals("substring score", 500, SpotlightEngine.fuzzyScore("play", "AirPlay"));
        assertEquals("no match score", 0, SpotlightEngine.fuzzyScore("zzz", "AirPlay"));
    }

    private void testSpotlightQuickActionsAll12() {
        long nowMs = System.currentTimeMillis();
        List<ContinuityClient.ClipboardEntry> seededClips = Arrays.asList(
                new ContinuityClient.ClipboardEntry(
                        "clip-1", "workstation", "text/plain",
                        "https://onix.example/deploy-status", "", false, nowMs),
                new ContinuityClient.ClipboardEntry(
                        "clip-2", "comet", "text/plain",
                        "482910", "482910", true, nowMs - 5_000L)
        );
        ContinuityClient.updateCachedState(new ContinuityClient.ContinuityState(
                "http://127.0.0.1:7777",
                nowMs,
                Collections.emptyList(),
                seededClips,
                Collections.emptyList(),
                Collections.emptyList()
        ));

        assertQuickActionMatch("airplay", "airplay_hub");
        assertQuickActionMatch("airplay", "airplay_tx_audio");
        assertQuickActionMatch("airplay", "airplay_tx_screen");
        assertQuickActionMatch("airplay", "airplay_rx_display");

        assertQuickActionMatch("cast", "airplay_hub");
        assertQuickActionMatch("castbridge", "airplay_tx_audio");
        assertQuickActionMatch("kite", "airplay_tx_screen");
        assertQuickActionMatch("mirror", "airplay_hub");
        assertQuickActionMatch("mirror", "airplay_tx_screen");
        assertQuickActionMatch("homepod", "airplay_hub");
        assertQuickActionMatch("homepod", "airplay_tx_audio");
        assertQuickActionMatch("apple tv", "airplay_hub");
        assertQuickActionMatch("apple tv", "airplay_tx_screen");
        assertQuickActionMatch("widget", "manage_widgets");
        assertQuickActionMatch("remove widget", "manage_widgets");

        assertQuickActionPrefixMatch("clip", "clip_ring:");
        assertQuickActionPrefixMatch("clipboard", "clip_ring:");
        assertQuickActionPrefixMatch("ring", "clip_ring:");

        List<SpotlightEngine.Result> filtered = SpotlightEngine.searchQuickActions("clip deploy-status");
        assertTrue("filtered 'clip deploy-status' must return matching clip entry",
                filtered.size() == 1 && "clip_ring:clip-1".equals(filtered.get(0).actionId));
    }

    // -------------------------------------------------------------------------
    // Group 2: Continuity & AirPlay Contracts
    // -------------------------------------------------------------------------

    private void testContinuityOtpPositive() {
        assertEquals("plain 6-digit OTP", "482910",
                ContinuityClient.extractOtpCode("Messages", "Your code is 482910"));
        assertEquals("Google G-prefix OTP", "193847",
                ContinuityClient.extractOtpCode("Google", "G-193847 is your Google verification code."));
        assertEquals("hyphenated 6-digit OTP", "123456",
                ContinuityClient.extractOtpCode("Auth", "Your one-time passcode is 123-456"));
        assertEquals("sign-in 6-digit OTP", "847291",
                ContinuityClient.extractOtpCode("Security", "Use 847291 to sign in to your account"));
    }

    private void testContinuityOtpNegative() {
        assertNull("year 2026 must not be extracted as OTP",
                ContinuityClient.extractOtpCode("Security", "Updated policy code in 2026"));
        assertNull("dollar price must not be extracted as OTP",
                ContinuityClient.extractOtpCode("Receipt", "Verification payment $1234.56 confirmed"));
        assertNull("USD amount must not be extracted as OTP",
                ContinuityClient.extractOtpCode("Receipt", "Confirm charge USD 4500"));
        assertNull("order number must not be extracted as OTP",
                ContinuityClient.extractOtpCode("Confirm", "Order #987654 confirmed"));
        assertNull("URL path digits must not be extracted as OTP",
                ContinuityClient.extractOtpCode("Verify", "Open https://example.com/verify/654321 now"));
        assertNull("digits without OTP keyword must return null",
                ContinuityClient.extractOtpCode("Chat", "Meet me at 482910"));
        assertNull("null/empty input must return null",
                ContinuityClient.extractOtpCode(null, ""));
    }

    private void testContinuityTargetHostCandidatesAndShareMime() throws Exception {
        // 1. AndroidManifest must register ACTION_SEND with mimeType="*/*" on ProcessTextActivity.
        Document doc = parseXml(repoRoot.resolve("AndroidManifest.xml"));
        Element processText = findManifestComponent(doc, "activity", "ProcessTextActivity");
        assertTrue("ProcessTextActivity must exist", processText != null);
        boolean hasWildcardSend = false;
        NodeList filters = processText.getElementsByTagName("intent-filter");
        for (int i = 0; i < filters.getLength(); i++) {
            Element f = (Element) filters.item(i);
            boolean isSend = false;
            NodeList actions = f.getElementsByTagName("action");
            for (int j = 0; j < actions.getLength(); j++) {
                Element a = (Element) actions.item(j);
                if ("android.intent.action.SEND".equals(a.getAttributeNS(ANDROID_NS, "name"))) {
                    isSend = true;
                }
            }
            if (!isSend) continue;
            NodeList datas = f.getElementsByTagName("data");
            for (int j = 0; j < datas.getLength(); j++) {
                Element d = (Element) datas.item(j);
                if ("*/*".equals(d.getAttributeNS(ANDROID_NS, "mimeType"))) {
                    hasWildcardSend = true;
                }
            }
        }
        assertTrue("ProcessTextActivity ACTION_SEND must accept */* MIME type", hasWildcardSend);

        // 2. "node3" resolves to node3-1 tailnet URL even when primary is workstation.
        List<String> aspenCandidates = ContinuityClient.resolveTargetHostCandidates(
                "node3",
                "",
                BridgePrefs.DEFAULT_PRIMARY_URL,
                BridgePrefs.DEFAULT_PRIMARY_URL,
                BridgePrefs.DEFAULT_FALLBACK_URL);
        assertTrue("node3 must resolve to node3-1 URL",
                !aspenCandidates.isEmpty()
                        && BridgePrefs.DEFAULT_FALLBACK_URL.equals(aspenCandidates.get(0)));

        // When active/LAN URL is already an node3 endpoint, prioritize it before default fallback.
        List<String> aspenWithLan = ContinuityClient.resolveTargetHostCandidates(
                "node3",
                "https://node3.example.ts.net:7444",
                "https://node3-1.example.ts.net:7444",
                BridgePrefs.DEFAULT_PRIMARY_URL,
                BridgePrefs.DEFAULT_FALLBACK_URL);
        assertEquals("node3 LAN fast URL must come first",
                "https://node3.example.ts.net:7444", aspenWithLan.get(0));
        assertTrue("node3 tailnet URL must remain as fallback",
                aspenWithLan.contains(BridgePrefs.DEFAULT_FALLBACK_URL));

        // Desktop resolution must never misroute to node3.
        List<String> desktopCandidates = ContinuityClient.resolveTargetHostCandidates(
                "workstation",
                "",
                BridgePrefs.DEFAULT_FALLBACK_URL,
                BridgePrefs.DEFAULT_FALLBACK_URL,
                BridgePrefs.DEFAULT_FALLBACK_URL);
        assertTrue("workstation must resolve to DEFAULT_PRIMARY_URL",
                !desktopCandidates.isEmpty()
                        && BridgePrefs.DEFAULT_PRIMARY_URL.equals(desktopCandidates.get(0)));

        // 3. Generic file MIME classification and byte formatting.
        assertEquals("PDF badge", "PDF",
                ProcessTextActivity.classifyStreamBadgeLabel("application/pdf"));
        assertEquals("Video badge", "Video",
                ProcessTextActivity.classifyStreamBadgeLabel("video/mp4"));
        assertEquals("Archive badge", "Archive",
                ProcessTextActivity.classifyStreamBadgeLabel("application/zip"));
        assertEquals("Generic file badge", "File",
                ProcessTextActivity.classifyStreamBadgeLabel("application/octet-stream"));
        assertEquals("Image badge", "Image",
                ProcessTextActivity.classifyStreamBadgeLabel("image/png"));
        assertEquals("Format bytes", "512 B", ProcessTextActivity.formatByteSize(512L));
        assertEquals("Format KB", "12.5 KB", ProcessTextActivity.formatByteSize(12_800L));
        assertEquals("Format MB", "2.0 MB", ProcessTextActivity.formatByteSize(2L * 1024L * 1024L));
        assertEquals("Unknown size", "", ProcessTextActivity.formatByteSize(-1L));
    }

    private void testAirPlayEndpointConstants() {
        assertEquals("PKG_CASTBRIDGE", "com.castbridge", AirPlayBridge.PKG_CASTBRIDGE);
        assertEquals("PKG_KITE", "com.henry.kite", AirPlayBridge.PKG_KITE);
        assertEquals("PKG_AIRPLAY_SERVER", "io.github.jqssun.airplay", AirPlayBridge.PKG_AIRPLAY_SERVER);
        assertEquals("ALL_ENDPOINTS.length", 3, AirPlayBridge.ALL_ENDPOINTS.length);

        Set<String> pkgs = new HashSet<>();
        for (AirPlayBridge.Endpoint ep : AirPlayBridge.ALL_ENDPOINTS) {
            assertTrue("endpoint must be non-null", ep != null);
            assertTrue("endpoint id non-empty", ep.id != null && !ep.id.isEmpty());
            assertTrue("endpoint displayName non-empty", ep.displayName != null && !ep.displayName.isEmpty());
            pkgs.add(ep.packageName);
        }
        assertTrue("ALL_ENDPOINTS contains CastBridge", pkgs.contains(AirPlayBridge.PKG_CASTBRIDGE));
        assertTrue("ALL_ENDPOINTS contains Kite", pkgs.contains(AirPlayBridge.PKG_KITE));
        assertTrue("ALL_ENDPOINTS contains AirPlay Server", pkgs.contains(AirPlayBridge.PKG_AIRPLAY_SERVER));
    }

    // -------------------------------------------------------------------------
    // Group 3: OP-XY Design-System & Anti-Slop Contracts
    // -------------------------------------------------------------------------

    private void testNoDecorativeSlashes() throws IOException {
        List<String> violations = new ArrayList<>();

        for (Path xml : listFilesWithExt(repoRoot.resolve("res"), ".xml")) {
            String raw = Files.readString(xml, StandardCharsets.UTF_8);
            String stripped = XML_COMMENT_PATTERN.matcher(raw).replaceAll("");
            if (stripped.contains(" // ")) {
                violations.add(repoRoot.relativize(xml).toString());
            }
        }

        for (Path javaFile : listFilesWithExt(repoRoot.resolve("src"), ".java")) {
            String src = Files.readString(javaFile, StandardCharsets.UTF_8);
            for (String literal : extractJavaStringLiterals(src)) {
                if (literal.contains(" // ")) {
                    violations.add(repoRoot.relativize(javaFile) + " -> \"" + literal + "\"");
                }
            }
        }

        assertTrue("Found decorative ' // ' slashes: " + violations, violations.isEmpty());
    }

    private void testNoRetiredHexes() throws IOException {
        List<String> violations = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        files.addAll(listAllFiles(repoRoot.resolve("res")));
        files.addAll(listAllFiles(repoRoot.resolve("src")));

        for (Path file : files) {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            Matcher m = RETIRED_HEX_PATTERN.matcher(content);
            if (m.find()) {
                violations.add(repoRoot.relativize(file) + " (" + m.group() + ")");
            }
        }

        assertTrue("Found retired mud/neon hexes (" + RETIRED_HEXES + "): " + violations,
                violations.isEmpty());
    }

    private void testColorsLockedBaseAndV34() throws Exception {
        Path baseColorsPath = repoRoot.resolve("res/values/colors.xml");
        Path v34ColorsPath = repoRoot.resolve("res/values-v34/colors.xml");

        Map<String, String> baseColors = parseColorMap(baseColorsPath);
        Map<String, String> v34Colors = parseColorMap(v34ColorsPath);

        assertEquals("values/colors.xml te_carbon", "#FF000000",
                resolveColor("te_carbon", baseColors));
        assertEquals("values/colors.xml te_orange", "#FFFF4500",
                resolveColor("te_orange", baseColors));
        assertEquals("values/colors.xml te_bone", "#FFF2F1ED",
                resolveColor("te_bone", baseColors));

        // values-v34/colors.xml must lock Material 3 surfaces to neutral OP-XY tokens
        // without referencing Material You @android:color/system_* dynamic tinting.
        for (Map.Entry<String, String> e : v34Colors.entrySet()) {
            assertTrue("values-v34/colors.xml must not use dynamic system color: "
                            + e.getKey() + "=" + e.getValue(),
                    !e.getValue().contains("@android:color/system_"));
        }

        Map<String, String> effectiveV34 = new HashMap<>(baseColors);
        effectiveV34.putAll(v34Colors);

        assertEquals("values-v34 effective te_carbon", "#FF000000",
                resolveColor("te_carbon", effectiveV34));
        assertEquals("values-v34 effective te_orange", "#FFFF4500",
                resolveColor("te_orange", effectiveV34));
        assertEquals("values-v34 effective te_bone", "#FFF2F1ED",
                resolveColor("te_bone", effectiveV34));

        assertEquals("values-v34 m3_surface locked to #FF000000", "#FF000000",
                resolveColor("m3_surface", effectiveV34));
        assertEquals("values-v34 m3_primary locked to #FFFF4500", "#FFFF4500",
                resolveColor("m3_primary", effectiveV34));
        assertEquals("values-v34 m3_on_surface locked to #FFF2F1ED", "#FFF2F1ED",
                resolveColor("m3_on_surface", effectiveV34));
    }

    private void testAgentsMdSizeRatchet() throws IOException {
        Path agentsMd = repoRoot.resolve("AGENTS.md");
        assertTrue("AGENTS.md must exist", Files.isRegularFile(agentsMd));
        long size = Files.size(agentsMd);
        assertTrue("AGENTS.md size " + size + " exceeds " + AGENTS_MD_MAX_BYTES + " bytes",
                size <= AGENTS_MD_MAX_BYTES);
    }

    private void testWcagContrastBaseSurfaces() throws Exception {
        Map<String, String> colors = parseColorMap(repoRoot.resolve("res/values/colors.xml"));
        assertContrastAtLeast("values/colors.xml", "te_bone", "te_carbon", colors, 15.0);
        assertContrastAtLeast("values/colors.xml", "te_bone", "te_deck", colors, 12.0);
        assertContrastAtLeast("values/colors.xml", "te_bone", "te_keycap", colors, 12.0);
    }

    private void testWcagContrastSecondaryAndTrigger() throws Exception {
        Map<String, String> colors = parseColorMap(repoRoot.resolve("res/values/colors.xml"));
        assertContrastAtLeast("values/colors.xml", "te_gray", "te_carbon", colors, 5.5);
        assertContrastAtLeast("values/colors.xml", "te_gray", "te_deck", colors, 4.5);
        assertContrastAtLeast("values/colors.xml", "te_carbon", "te_orange", colors, 5.0);
    }

    private void testWcagContrastV34Tokens() throws Exception {
        Map<String, String> baseColors = parseColorMap(repoRoot.resolve("res/values/colors.xml"));
        Map<String, String> v34Colors = parseColorMap(repoRoot.resolve("res/values-v34/colors.xml"));
        Map<String, String> effectiveV34 = new HashMap<>(baseColors);
        effectiveV34.putAll(v34Colors);

        assertContrastAtLeast("values-v34", "te_bone", "te_carbon", effectiveV34, 15.0);
        assertContrastAtLeast("values-v34", "te_bone", "te_deck", effectiveV34, 12.0);
        assertContrastAtLeast("values-v34", "te_bone", "te_keycap", effectiveV34, 12.0);
        assertContrastAtLeast("values-v34", "te_gray", "te_carbon", effectiveV34, 5.5);
        assertContrastAtLeast("values-v34", "te_gray", "te_deck", effectiveV34, 4.5);
        assertContrastAtLeast("values-v34", "te_carbon", "te_orange", effectiveV34, 5.0);
        assertContrastAtLeast("values-v34", "m3_on_surface", "m3_surface", effectiveV34, 15.0);
        assertContrastAtLeast("values-v34", "m3_on_primary", "m3_primary", effectiveV34, 5.0);
    }

    private void testOp1EncoderHostAccents() throws Exception {
        Map<String, String> colors = parseColorMap(repoRoot.resolve("res/values/colors.xml"));
        assertEquals("te_host_desktop (bd)", "#FFFF4500", resolveColor("te_host_desktop", colors));
        assertEquals("te_host_node3 (a3)", "#FF7890A8", resolveColor("te_host_node3", colors));
        assertEquals("te_host_node1 (a1)", "#FF2EBD6E", resolveColor("te_host_node1", colors));
        assertEquals("te_host_node2 (a2)", "#FFE5A93C", resolveColor("te_host_node2", colors));
        assertEquals("te_host_air (air)", "#FFA8A8A4", resolveColor("te_host_air", colors));
        assertEquals("te_host_vm (vm/if)", "#FF8E8E93", resolveColor("te_host_vm", colors));
    }

    // -------------------------------------------------------------------------
    // Group 4: AndroidManifest, Touch-Target & XML Layout Regression Guards
    // -------------------------------------------------------------------------

    private void testManifestRequiredComponents() throws Exception {
        Document doc = parseXml(repoRoot.resolve("AndroidManifest.xml"));

        Element launcher = findManifestComponent(doc, "activity", "LauncherActivity");
        assertTrue("AndroidManifest.xml must declare LauncherActivity", launcher != null);

        Element session = findManifestComponent(doc, "activity", "SessionWindowActivity");
        assertTrue("AndroidManifest.xml must declare SessionWindowActivity", session != null);

        Element processText = findManifestComponent(doc, "activity", "ProcessTextActivity");
        assertTrue("AndroidManifest.xml must declare ProcessTextActivity", processText != null);

        Element airplaySheet = findManifestComponent(doc, "activity", "AirPlaySheetActivity");
        assertTrue("AndroidManifest.xml must declare AirPlaySheetActivity", airplaySheet != null);
        assertEquals("AirPlaySheetActivity android:exported must be false", "false",
                airplaySheet.getAttributeNS(ANDROID_NS, "exported"));

        Element fleetTile = findManifestComponent(doc, "service", "FleetTileService");
        assertTrue("AndroidManifest.xml must declare FleetTileService", fleetTile != null);
        assertEquals("FleetTileService permission",
                "android.permission.BIND_QUICK_SETTINGS_TILE",
                fleetTile.getAttributeNS(ANDROID_NS, "permission"));

        Element airplayTile = findManifestComponent(doc, "service", "AirPlayTileService");
        assertTrue("AndroidManifest.xml must declare AirPlayTileService", airplayTile != null);
        assertEquals("AirPlayTileService permission",
                "android.permission.BIND_QUICK_SETTINGS_TILE",
                airplayTile.getAttributeNS(ANDROID_NS, "permission"));
    }

    private void testSessionSmartChipsPlacement() throws Exception {
        Document doc = parseXml(repoRoot.resolve("res/layout/activity_session_window.xml"));
        Element chips = findElementById(doc, "session_smart_chips_scroll");
        Element primaryPane = findElementById(doc, "session_primary_pane_container");

        assertTrue("session_smart_chips_scroll must exist", chips != null);
        assertTrue("session_primary_pane_container must exist", primaryPane != null);

        Node cur = chips.getParentNode();
        while (cur != null) {
            if (cur == primaryPane) {
                throw new AssertionError(
                        "session_smart_chips_scroll must NOT be a descendant of session_primary_pane_container");
            }
            cur = cur.getParentNode();
        }
    }

    private void testSessionKeybarContract() throws Exception {
        Document doc = parseXml(repoRoot.resolve("res/layout/activity_session_window.xml"));
        Element layerBtn = findElementById(doc, "session_btn_keybar_layer");
        Element keybarScroll = findElementById(doc, "session_keybar_scroll");

        assertTrue("session_btn_keybar_layer must exist", layerBtn != null);
        assertTrue("session_keybar_scroll must exist", keybarScroll != null);
        assertEquals("session_keybar_scroll android:fillViewport", "true",
                keybarScroll.getAttributeNS(ANDROID_NS, "fillViewport"));
    }

    private void testLauncherLayoutContract() throws Exception {
        Document doc = parseXml(repoRoot.resolve("res/layout/activity_launcher.xml"));
        Element root = findElementById(doc, "launcher_root");
        assertTrue("launcher_root must exist", root != null);

        Element firstChild = firstChildElement(root);
        assertTrue("launcher_root must have a child element", firstChild != null);
        assertEquals("first child of launcher_root must be launcher_op_wallpaper",
                "launcher_op_wallpaper", normalizeId(firstChild.getAttributeNS(ANDROID_NS, "id")));

        Element airplayBtn = findElementById(doc, "launcher_btn_airplay");
        Element customizeBtn = findElementById(doc, "launcher_btn_customize");
        assertTrue("launcher_btn_airplay must exist", airplayBtn != null);
        assertTrue("launcher_btn_customize must exist", customizeBtn != null);
        assertTrue("launcher_btn_airplay and launcher_btn_customize must share the same parent",
                airplayBtn.getParentNode() != null
                        && airplayBtn.getParentNode() == customizeBtn.getParentNode());
    }

    private void testTouchTargetsLauncherCircular() throws Exception {
        Document doc = parseXml(repoRoot.resolve("res/layout/activity_launcher.xml"));
        String[] circularIds = new String[] {
                "launcher_btn_customize",
                "launcher_btn_airplay",
                "launcher_pill_voice",
                "launcher_pill_fleet",
                "fleet_btn_back",
                "fleet_btn_spawn",
                "drawer_btn_voice",
                "drawer_btn_close"
        };
        for (String id : circularIds) {
            assertSquareTouchTargetAtLeast(doc, "activity_launcher.xml", id, 36.0);
        }
    }

    private void testTouchTargetsSessionCircular() throws Exception {
        Document doc = parseXml(repoRoot.resolve("res/layout/activity_session_window.xml"));
        String[] circularIds = new String[] {
                "session_btn_back",
                "session_btn_voice",
                "session_btn_camera",
                "session_btn_ports",
                "session_btn_approve",
                "session_btn_beam",
                "session_btn_more"
        };
        for (String id : circularIds) {
            assertSquareTouchTargetAtLeast(doc, "activity_session_window.xml", id, 36.0);
        }
    }

    private void testSessionKeybarRowOrdering() throws Exception {
        Document doc = parseXml(repoRoot.resolve("res/layout/activity_session_window.xml"));
        Element row = findElementById(doc, "session_keybar_row");
        assertTrue("session_keybar_row must exist", row != null);

        List<Element> children = directChildElements(row);
        int cameraIdx = -1;
        int layerIdx = -1;
        int scrollIdx = -1;
        Element scrollEl = null;

        for (int i = 0; i < children.size(); i++) {
            String cid = normalizeId(children.get(i).getAttributeNS(ANDROID_NS, "id"));
            if ("session_btn_camera".equals(cid)) {
                cameraIdx = i;
            } else if ("session_btn_keybar_layer".equals(cid)) {
                layerIdx = i;
            } else if ("session_keybar_scroll".equals(cid)) {
                scrollIdx = i;
                scrollEl = children.get(i);
            }
        }

        assertTrue("session_btn_camera must be a direct child of session_keybar_row", cameraIdx >= 0);
        assertTrue("session_btn_keybar_layer must be a direct child of session_keybar_row", layerIdx >= 0);
        assertTrue("session_keybar_scroll must be a direct child of session_keybar_row", scrollIdx >= 0);
        assertTrue("session_keybar_scroll (idx=" + scrollIdx
                        + ") must come after session_btn_camera (idx=" + cameraIdx + ")",
                scrollIdx > cameraIdx);
        assertTrue("session_keybar_scroll (idx=" + scrollIdx
                        + ") must come after session_btn_keybar_layer (idx=" + layerIdx + ")",
                scrollIdx > layerIdx);
        assertEquals("session_keybar_scroll android:fillViewport", "true",
                scrollEl.getAttributeNS(ANDROID_NS, "fillViewport"));
    }

    private void testSessionEdgeToEdgeConsumesInsets() throws IOException {
        Path activityFile = repoRoot.resolve(
                "src/ch/onixresearch/rexbridge/SessionWindowActivity.java");
        String src = Files.readString(activityFile, StandardCharsets.UTF_8);
        String body = extractMethodBody(src, "void applyEdgeToEdgeInsets()", "SessionWindowActivity.java");
        assertTrue("applyEdgeToEdgeInsets() must return WindowInsets.CONSUMED",
                body.contains("return WindowInsets.CONSUMED;"));
    }

    // -------------------------------------------------------------------------
    // Group 5: Legacy Slop & Hardware Fidelity Regression Guards
    // -------------------------------------------------------------------------

    private void testLauncherWidgetHostContracts() throws IOException {
        Path hostFile = repoRoot.resolve(
                "src/ch/onixresearch/rexbridge/LauncherWidgetHost.java");
        String src = Files.readString(hostFile, StandardCharsets.UTF_8);

        assertTrue("LauncherWidgetHost.java must not regress to CARD_CORNER_RADIUS_DP = 24",
                !Pattern.compile("CARD_CORNER_RADIUS_DP\\s*=\\s*24\\b").matcher(src).find());

        Matcher radiusMatcher = Pattern.compile("CARD_CORNER_RADIUS_DP\\s*=\\s*([0-9]+)\\s*;").matcher(src);
        assertTrue("LauncherWidgetHost.java must define CARD_CORNER_RADIUS_DP", radiusMatcher.find());
        int radiusDp = Integer.parseInt(radiusMatcher.group(1));
        assertTrue("CARD_CORNER_RADIUS_DP must be <= 16dp (was " + radiusDp + ")", radiusDp <= 16);

        assertTrue("LauncherWidgetHost.java must preserve removeWidget(", src.contains("void removeWidget("));
        assertTrue("LauncherWidgetHost.java must preserve removeAllWidgets(", src.contains("void removeAllWidgets("));
        assertTrue("LauncherWidgetHost.java must preserve showManageWidgetsSheet(",
                src.contains("void showManageWidgetsSheet("));
        assertTrue("LauncherWidgetHost.java must preserve R.drawable.ic_close", src.contains("ic_close"));
    }

    private void testNoBevelLayerListDrawables() throws Exception {
        String[] drawables = new String[] {
                "res/drawable/bg_key_cap.xml",
                "res/drawable/bg_dock_pill.xml"
        };
        for (String rel : drawables) {
            Path path = repoRoot.resolve(rel);
            assertTrue("Drawable must exist: " + rel, Files.isRegularFile(path));
            Document doc = parseXml(path);
            String rootTag = doc.getDocumentElement().getTagName();
            assertTrue(rel + " must not use <layer-list> bevel root (was <" + rootTag + ">)",
                    !"layer-list".equals(rootTag));
            assertEquals(rel + " must contain zero <layer-list> elements",
                    0, doc.getElementsByTagName("layer-list").getLength());
        }
    }

    private void testGhosttyImeAndOpxyAnsi16() throws IOException {
        Path viewFile = repoRoot.resolve(
                "src/ch/onixresearch/rexbridge/GhosttyTerminalView.java");
        String src = Files.readString(viewFile, StandardCharsets.UTF_8);

        String imeBody = extractMethodBody(
                src, "InputConnection onCreateInputConnection(EditorInfo", "GhosttyTerminalView.java");
        assertTrue("onCreateInputConnection must set TYPE_TEXT_FLAG_NO_SUGGESTIONS",
                imeBody.contains("TYPE_TEXT_FLAG_NO_SUGGESTIONS"));
        assertTrue("onCreateInputConnection must set IME_FLAG_NO_EXTRACT_UI",
                imeBody.contains("IME_FLAG_NO_EXTRACT_UI"));

        assertTrue("GhosttyTerminalView must define OPXY_DEFAULT_BG_RGB = 0x000000",
                Pattern.compile("OPXY_DEFAULT_BG_RGB\\s*=\\s*0x000000\\b").matcher(src).find());
        assertTrue("GhosttyTerminalView must define OPXY_DEFAULT_FG_RGB = 0xF2F1ED",
                Pattern.compile("(?i)OPXY_DEFAULT_FG_RGB\\s*=\\s*0xF2F1ED\\b").matcher(src).find());
        assertTrue("GhosttyTerminalView must define OPXY_VERMILION = 0xFFFF4500",
                Pattern.compile("(?i)OPXY_VERMILION\\s*=\\s*0xFFFF4500\\b").matcher(src).find());
        assertTrue("GhosttyTerminalView OSC palette must set #F2F1ED fg (OSC 10)",
                src.contains("]10;rgb:f2/f1/ed"));
        assertTrue("GhosttyTerminalView OSC palette must set #000000 bg (OSC 11)",
                src.contains("]11;rgb:00/00/00"));
        assertTrue("GhosttyTerminalView OSC palette must set #FF4500 cursor (OSC 12)",
                src.contains("]12;rgb:ff/45/00"));

        int ansiIdx = src.indexOf("OPXY_ANSI_16");
        assertTrue("GhosttyTerminalView must define OPXY_ANSI_16", ansiIdx >= 0);
        int open = src.indexOf('{', ansiIdx);
        int close = src.indexOf("};", open);
        assertTrue("OPXY_ANSI_16 initializer bounds not found", open > ansiIdx && close > open);
        String ansiBlock = src.substring(open, close);
        List<String> foundHexes = new ArrayList<>();
        Matcher hexMatcher = Pattern.compile("0x[0-9A-Fa-f]{8}").matcher(ansiBlock);
        while (hexMatcher.find()) {
            foundHexes.add(hexMatcher.group().toUpperCase(Locale.US));
        }
        assertEquals("OPXY_ANSI_16 color count", 16, foundHexes.size());
        for (int i = 0; i < EXPECTED_OPXY_ANSI_16.size(); i++) {
            assertEquals("OPXY_ANSI_16[" + i + "]",
                    EXPECTED_OPXY_ANSI_16.get(i).toUpperCase(Locale.US),
                    foundHexes.get(i));
        }
    }

    // -------------------------------------------------------------------------
    // Group 6: Folded/Unfolded Dual-Pane & PixelVisualAudit Self-Tests
    // -------------------------------------------------------------------------

    private void testLauncherFoldedAndUnfoldedDualPane() throws Exception {
        Document doc = parseXml(repoRoot.resolve("res/layout/activity_launcher.xml"));

        Element foldedWidgets = findElementById(doc, "launcher_folded_widgets_host");
        Element widgetsColumn = findElementById(doc, "launcher_widgets_column");
        Element homeBody = findElementById(doc, "launcher_home_body");
        Element dock = findElementById(doc, "launcher_dock");
        Element airplayBtn = findElementById(doc, "launcher_btn_airplay");
        Element customizeBtn = findElementById(doc, "launcher_btn_customize");

        assertTrue("activity_launcher.xml must declare launcher_folded_widgets_host", foldedWidgets != null);
        assertTrue("activity_launcher.xml must declare launcher_widgets_column", widgetsColumn != null);
        assertTrue("activity_launcher.xml must declare launcher_home_body", homeBody != null);
        assertTrue("activity_launcher.xml must declare launcher_dock", dock != null);
        assertTrue("activity_launcher.xml must declare launcher_btn_airplay", airplayBtn != null);
        assertTrue("activity_launcher.xml must declare launcher_btn_customize", customizeBtn != null);

        assertTrue("launcher_folded_widgets_host must be inside launcher_home_body",
                isDescendantOf(foldedWidgets, homeBody));
        assertTrue("launcher_widgets_column must be inside launcher_home_body",
                isDescendantOf(widgetsColumn, homeBody));
        assertEquals("launcher_dock android:orientation", "horizontal",
                dock.getAttributeNS(ANDROID_NS, "orientation"));
    }

    private void testSessionFoldDualPaneAndTabletop() throws Exception {
        Document doc = parseXml(repoRoot.resolve("res/layout/activity_session_window.xml"));

        Element splitDivider = findElementById(doc, "session_split_divider");
        Element splitHandle = findElementById(doc, "session_split_handle");
        Element secondaryContainer = findElementById(doc, "session_secondary_pane_container");
        Element ghosttySecondary = findElementById(doc, "session_ghostty_secondary");
        Element tabletopDeck = findElementById(doc, "session_tabletop_deck");
        Element tabletopTrackpad = findElementById(doc, "session_tabletop_trackpad");

        assertTrue("activity_session_window.xml must declare session_split_divider", splitDivider != null);
        assertTrue("activity_session_window.xml must declare session_split_handle", splitHandle != null);
        assertTrue("activity_session_window.xml must declare session_secondary_pane_container",
                secondaryContainer != null);
        assertTrue("activity_session_window.xml must declare session_ghostty_secondary",
                ghosttySecondary != null);
        assertTrue("activity_session_window.xml must declare session_tabletop_deck", tabletopDeck != null);
        assertTrue("activity_session_window.xml must declare session_tabletop_trackpad",
                tabletopTrackpad != null);

        assertTrue("session_split_handle must be inside session_split_divider",
                isDescendantOf(splitHandle, splitDivider));
        assertTrue("session_ghostty_secondary must be inside session_secondary_pane_container",
                isDescendantOf(ghosttySecondary, secondaryContainer));
        assertTrue("session_tabletop_trackpad must be inside session_tabletop_deck",
                isDescendantOf(tabletopTrackpad, tabletopDeck));
    }

    private void testLauncherWiresWallpaperAirPlayContinuityFonts() throws IOException {
        Path launcherFile = repoRoot.resolve(
                "src/ch/onixresearch/rexbridge/LauncherActivity.java");
        String src = Files.readString(launcherFile, StandardCharsets.UTF_8);

        assertTrue("LauncherActivity.java must wire OpWallpaperView",
                src.contains("OpWallpaperView"));
        assertTrue("LauncherActivity.java must wire AirPlayBridge",
                src.contains("AirPlayBridge.showSheet(") || src.contains("AirPlayBridge."));
        assertTrue("LauncherActivity.java must wire ContinuityClient",
                src.contains("ContinuityClient."));
        assertTrue("LauncherActivity.java must wire OpFonts",
                src.contains("OpFonts.regular(") && src.contains("OpFonts.medium("));

        List<String> slashViolations = new ArrayList<>();
        for (String literal : extractJavaStringLiterals(src)) {
            if (literal.contains(" // ")) {
                slashViolations.add("\"" + literal + "\"");
            }
        }
        assertTrue("LauncherActivity.java must contain zero ' // ' UI strings: " + slashViolations,
                slashViolations.isEmpty());
    }

    private void testVisualAuditValidSyntheticPass() throws Exception {
        ensureVisualAuditCompiled();
        Path xml = writeTempFile("valid_layout.xml",
                "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n"
                        + "<hierarchy rotation=\"0\">\n"
                        + "  <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/launcher_root\" class=\"android.widget.FrameLayout\" clickable=\"false\" visible-to-user=\"true\" bounds=\"[0,0][1080,2424]\">\n"
                        + "    <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/launcher_header\" class=\"android.widget.LinearLayout\" clickable=\"false\" visible-to-user=\"true\" bounds=\"[60,120][1020,240]\">\n"
                        + "      <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/launcher_btn_airplay\" class=\"android.widget.ImageButton\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[800,130][893,223]\" />\n"
                        + "      <node index=\"1\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/launcher_btn_customize\" class=\"android.widget.ImageButton\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[913,130][1006,223]\" />\n"
                        + "    </node>\n"
                        + "    <node index=\"1\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/launcher_dock\" class=\"android.widget.LinearLayout\" clickable=\"false\" visible-to-user=\"true\" bounds=\"[40,2060][1040,2220]\">\n"
                        + "      <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/dock_0\" class=\"android.widget.LinearLayout\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[80,2080][260,2200]\" />\n"
                        + "      <node index=\"1\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/dock_1\" class=\"android.widget.LinearLayout\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[300,2080][480,2200]\" />\n"
                        + "      <node index=\"2\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/dock_2\" class=\"android.widget.LinearLayout\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[520,2082][700,2202]\" />\n"
                        + "      <node index=\"3\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/dock_3\" class=\"android.widget.LinearLayout\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[740,2080][920,2200]\" />\n"
                        + "    </node>\n"
                        + "  </node>\n"
                        + "</hierarchy>\n");

        ProcessResult xmlRes = runVisualAudit(
                "--xml", xml.toString(),
                "--width", "1080",
                "--height", "2424",
                "--density", "390");
        assertEquals("PixelVisualAudit valid XML exit code", 0, xmlRes.exitCode);
        assertTrue("valid XML JSON must report pass: " + xmlRes.stdout,
                xmlRes.stdout.contains("\"status\":\"pass\""));
        assertTrue("valid XML JSON must report 6 clickables: " + xmlRes.stdout,
                xmlRes.stdout.contains("\"clickable_checked\":6"));

        Path oledPng = writeSyntheticOledPng("valid_oled.png", 360, 640);
        ProcessResult pngRes = runVisualAudit(
                "--png", oledPng.toString(),
                "--width", "360",
                "--height", "640",
                "--expect-oled");
        assertEquals("PixelVisualAudit valid OLED PNG exit code", 0, pngRes.exitCode);
        assertTrue("valid OLED PNG JSON must report pass: " + pngRes.stdout,
                pngRes.stdout.contains("\"status\":\"pass\""));
        assertTrue("valid OLED PNG must not be blank_frame: " + pngRes.stdout,
                pngRes.stdout.contains("\"blank_frame\":false"));
    }

    private void testVisualAuditFailsOnClippedButton() throws Exception {
        ensureVisualAuditCompiled();
        Path xml = writeTempFile("clipped_button.xml",
                "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n"
                        + "<hierarchy rotation=\"0\">\n"
                        + "  <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/session_keybar_row\" class=\"android.widget.LinearLayout\" clickable=\"false\" visible-to-user=\"true\" bounds=\"[0,2100][1080,2240]\">\n"
                        + "    <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/btn_offscreen_right\" class=\"android.widget.TextView\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[1020,2120][1130,2210]\" />\n"
                        + "    <node index=\"1\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/btn_negative_left\" class=\"android.widget.TextView\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[-15,2120][85,2210]\" />\n"
                        + "  </node>\n"
                        + "</hierarchy>\n");

        ProcessResult res = runVisualAudit(
                "--xml", xml.toString(),
                "--width", "1080",
                "--height", "2424",
                "--density", "390");
        assertTrue("PixelVisualAudit must fail on clipped buttons (exit=" + res.exitCode + ")",
                res.exitCode != 0);
        assertTrue("clipped XML must report clipping_violations:2: " + res.stdout,
                res.stdout.contains("\"clipping_violations\":2"));
    }

    private void testVisualAuditFailsOnPairwiseSiblingOverlap() throws Exception {
        ensureVisualAuditCompiled();
        Path xml = writeTempFile("pairwise_overlap.xml",
                "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n"
                        + "<hierarchy rotation=\"0\">\n"
                        + "  <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/session_keybar\" class=\"android.widget.LinearLayout\" clickable=\"false\" visible-to-user=\"true\" bounds=\"[0,2100][1080,2240]\">\n"
                        + "    <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/key_esc\" text=\"ESC\" class=\"android.widget.TextView\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[120,2120][240,2210]\" />\n"
                        + "    <node index=\"1\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/key_tab\" text=\"TAB\" class=\"android.widget.TextView\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[200,2120][320,2210]\" />\n"
                        + "  </node>\n"
                        + "</hierarchy>\n");

        ProcessResult res = runVisualAudit(
                "--xml", xml.toString(),
                "--width", "1080",
                "--height", "2424",
                "--density", "390");
        assertTrue("PixelVisualAudit must fail on generalized pairwise sibling overlap",
                res.exitCode != 0);
        assertTrue("pairwise overlap must report pairwise_overlap_violations:1: " + res.stdout,
                res.stdout.contains("\"pairwise_overlap_violations\":1"));
    }

    private void testVisualAuditFailsOnUndersizedTouchTarget() throws Exception {
        ensureVisualAuditCompiled();
        Path xml = writeTempFile("undersized_target.xml",
                "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n"
                        + "<hierarchy rotation=\"0\">\n"
                        + "  <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/launcher_header\" class=\"android.widget.LinearLayout\" clickable=\"false\" visible-to-user=\"true\" bounds=\"[0,100][1080,260]\">\n"
                        + "    <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/tiny_chip\" class=\"android.widget.TextView\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[100,120][132,152]\" />\n"
                        + "    <node index=\"1\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/launcher_btn_airplay\" class=\"android.widget.ImageButton\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[800,120][860,210]\" />\n"
                        + "  </node>\n"
                        + "</hierarchy>\n");

        ProcessResult res = runVisualAudit(
                "--xml", xml.toString(),
                "--width", "1080",
                "--height", "2424",
                "--density", "390");
        assertTrue("PixelVisualAudit must fail on undersized/non-square touch targets",
                res.exitCode != 0);
        assertTrue("undersized targets must report touch_target_violations:2: " + res.stdout,
                res.stdout.contains("\"touch_target_violations\":2"));
    }

    private void testVisualAuditFailsOnMisalignedDock() throws Exception {
        ensureVisualAuditCompiled();
        Path xml = writeTempFile("misaligned_dock.xml",
                "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n"
                        + "<hierarchy rotation=\"0\">\n"
                        + "  <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/launcher_dock\" class=\"android.widget.LinearLayout\" clickable=\"false\" visible-to-user=\"true\" bounds=\"[40,2060][1040,2240]\">\n"
                        + "    <node index=\"0\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/dock_a\" class=\"android.widget.LinearLayout\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[80,2080][260,2200]\" />\n"
                        + "    <node index=\"1\" package=\"ch.onixresearch.rexbridge\" resource-id=\"ch.onixresearch.rexbridge:id/dock_b\" class=\"android.widget.LinearLayout\" clickable=\"true\" visible-to-user=\"true\" bounds=\"[320,2096][500,2232]\" />\n"
                        + "  </node>\n"
                        + "</hierarchy>\n");

        ProcessResult res = runVisualAudit(
                "--xml", xml.toString(),
                "--width", "1080",
                "--height", "2424",
                "--density", "390");
        assertTrue("PixelVisualAudit must fail on misaligned launcher_dock children",
                res.exitCode != 0);
        assertTrue("misaligned dock must report dock_alignment_violations:2: " + res.stdout,
                res.stdout.contains("\"dock_alignment_violations\":2"));
    }

    private void testVisualAuditFailsOnBlankAndWashoutPng() throws Exception {
        ensureVisualAuditCompiled();

        Path blankPng = writeSolidPng("blank_black.png", 200, 300, 0xFF000000);
        ProcessResult blankRes = runVisualAudit(
                "--png", blankPng.toString(),
                "--width", "200",
                "--height", "300",
                "--expect-oled");
        assertTrue("PixelVisualAudit must fail on solid blank PNG", blankRes.exitCode != 0);
        assertTrue("blank PNG must set blank_frame:true: " + blankRes.stdout,
                blankRes.stdout.contains("\"blank_frame\":true"));

        Path washoutPng = writeWashoutPng("washout_light.png", 200, 300);
        ProcessResult washoutRes = runVisualAudit(
                "--png", washoutPng.toString(),
                "--width", "200",
                "--height", "300",
                "--expect-oled");
        assertTrue("PixelVisualAudit must fail on washed-out light PNG with --expect-oled",
                washoutRes.exitCode != 0);
        assertTrue("washout PNG must flag png_oled_washout: " + washoutRes.stdout,
                washoutRes.stdout.contains("png_oled_washout"));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static void assertCalcResult(
            String expr, SpotlightEngine.Result result, String expectedTitle, String expectedCopy) {
        assertTrue("evaluateExpression(\"" + expr + "\") returned null", result != null);
        assertEquals("kind for " + expr, SpotlightEngine.Kind.CALC, result.kind);
        assertEquals("title for " + expr, expectedTitle, result.title);
        assertEquals("copyValue for " + expr, expectedCopy, result.copyValue);
    }

    private static void assertQuickActionMatch(String query, String expectedActionId) {
        List<SpotlightEngine.Result> results = SpotlightEngine.searchQuickActions(query);
        for (SpotlightEngine.Result r : results) {
            if (r.kind == SpotlightEngine.Kind.QUICK_ACTION && expectedActionId.equals(r.actionId)) {
                return;
            }
        }
        throw new AssertionError("Quick-action query \"" + query
                + "\" did not return actionId=" + expectedActionId
                + " (got " + results.size() + " results)");
    }

    private static void assertQuickActionPrefixMatch(String query, String expectedPrefix) {
        List<SpotlightEngine.Result> results = SpotlightEngine.searchQuickActions(query);
        for (SpotlightEngine.Result r : results) {
            if (r.kind == SpotlightEngine.Kind.QUICK_ACTION
                    && r.actionId != null
                    && r.actionId.startsWith(expectedPrefix)) {
                return;
            }
        }
        throw new AssertionError("Quick-action query \"" + query
                + "\" did not return actionId starting with \"" + expectedPrefix
                + "\" (got " + results.size() + " results)");
    }

    private static Document parseXml(Path path) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        DocumentBuilder builder = factory.newDocumentBuilder();
        return builder.parse(path.toFile());
    }

    private static Map<String, String> parseColorMap(Path path) throws Exception {
        Document doc = parseXml(path);
        NodeList nodes = doc.getElementsByTagName("color");
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Element el = (Element) nodes.item(i);
            String name = el.getAttribute("name").trim();
            String val = el.getTextContent().trim();
            if (!name.isEmpty()) {
                map.put(name, val);
            }
        }
        return map;
    }

    private static String resolveColor(String name, Map<String, String> map) {
        String current = name;
        for (int hop = 0; hop < 8; hop++) {
            String val = map.get(current);
            if (val == null) {
                throw new AssertionError("Missing color token: " + current);
            }
            if (val.startsWith("@color/")) {
                current = val.substring("@color/".length());
            } else {
                return val.toUpperCase(Locale.US);
            }
        }
        throw new AssertionError("Color alias cycle resolving: " + name);
    }

    private static Element findManifestComponent(Document doc, String tag, String simpleClassName) {
        NodeList nodes = doc.getElementsByTagName(tag);
        for (int i = 0; i < nodes.getLength(); i++) {
            Element el = (Element) nodes.item(i);
            String name = el.getAttributeNS(ANDROID_NS, "name");
            if (name.equals("." + simpleClassName)
                    || name.equals("ch.onixresearch.rexbridge." + simpleClassName)
                    || name.endsWith("." + simpleClassName)) {
                return el;
            }
        }
        return null;
    }

    private static Element findElementById(Document doc, String targetId) {
        NodeList all = doc.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++) {
            Element el = (Element) all.item(i);
            String idAttr = el.getAttributeNS(ANDROID_NS, "id");
            if (targetId.equals(normalizeId(idAttr))) {
                return el;
            }
        }
        return null;
    }

    private static String normalizeId(String rawId) {
        if (rawId == null) return "";
        if (rawId.startsWith("@+id/")) return rawId.substring(5);
        if (rawId.startsWith("@id/")) return rawId.substring(4);
        return rawId;
    }

    private static Element firstChildElement(Element parent) {
        Node child = parent.getFirstChild();
        while (child != null) {
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                return (Element) child;
            }
            child = child.getNextSibling();
        }
        return null;
    }

    private static List<Element> directChildElements(Element parent) {
        List<Element> out = new ArrayList<>();
        Node child = parent.getFirstChild();
        while (child != null) {
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                out.add((Element) child);
            }
            child = child.getNextSibling();
        }
        return out;
    }

    private static void assertContrastAtLeast(
            String scope, String fgToken, String bgToken, Map<String, String> colors, double minRatio) {
        String fgHex = resolveColor(fgToken, colors);
        String bgHex = resolveColor(bgToken, colors);
        double ratio = contrastRatio(fgHex, bgHex);
        assertTrue(String.format(Locale.US,
                        "%s WCAG contrast %s (%s) on %s (%s) = %.2f < %.2f",
                        scope, fgToken, fgHex, bgToken, bgHex, ratio, minRatio),
                ratio >= minRatio);
    }

    private static double contrastRatio(String hexA, String hexB) {
        double lA = relativeLuminance(hexA);
        double lB = relativeLuminance(hexB);
        double lighter = Math.max(lA, lB);
        double darker = Math.min(lA, lB);
        return (lighter + 0.05) / (darker + 0.05);
    }

    private static double relativeLuminance(String hex) {
        int[] rgb = parseHexRgb(hex);
        double r = linearizeSrgbChannel(rgb[0] / 255.0);
        double g = linearizeSrgbChannel(rgb[1] / 255.0);
        double b = linearizeSrgbChannel(rgb[2] / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearizeSrgbChannel(double c) {
        return c <= 0.04045 ? (c / 12.92) : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static int[] parseHexRgb(String rawHex) {
        assertTrue("Color hex must start with #: " + rawHex, rawHex != null && rawHex.startsWith("#"));
        String digits = rawHex.substring(1);
        if (digits.length() == 8) {
            int alpha = Integer.parseInt(digits.substring(0, 2), 16);
            assertEquals("Contrast token must be opaque (FF alpha) for " + rawHex, 0xFF, alpha);
            digits = digits.substring(2);
        }
        assertEquals("Expected #RRGGBB or #AARRGGBB hex for " + rawHex, 6, digits.length());
        int r = Integer.parseInt(digits.substring(0, 2), 16);
        int g = Integer.parseInt(digits.substring(2, 4), 16);
        int b = Integer.parseInt(digits.substring(4, 6), 16);
        return new int[] { r, g, b };
    }

    private static void assertSquareTouchTargetAtLeast(
            Document doc, String layoutName, String elementId, double minDp) {
        Element el = findElementById(doc, elementId);
        assertTrue(layoutName + ": element " + elementId + " must exist", el != null);
        String rawW = el.getAttributeNS(ANDROID_NS, "layout_width");
        String rawH = el.getAttributeNS(ANDROID_NS, "layout_height");
        double wDp = parseDp(layoutName + ":" + elementId + ":layout_width", rawW);
        double hDp = parseDp(layoutName + ":" + elementId + ":layout_height", rawH);
        assertTrue(String.format(Locale.US,
                        "%s: %s must be square (width=%.1fdp, height=%.1fdp)",
                        layoutName, elementId, wDp, hDp),
                Math.abs(wDp - hDp) < 0.001);
        assertTrue(String.format(Locale.US,
                        "%s: %s touch target %.1fdp < %.1fdp",
                        layoutName, elementId, wDp, minDp),
                wDp >= minDp);
    }

    private static double parseDp(String label, String rawDimen) {
        Matcher m = DP_DIMEN_PATTERN.matcher(rawDimen == null ? "" : rawDimen.trim());
        assertTrue(label + " must be an explicit dp dimension (was \"" + rawDimen + "\")", m.matches());
        return Double.parseDouble(m.group(1));
    }

    private static String extractMethodBody(String src, String signaturePrefix, String fileName) {
        int sigIdx = src.indexOf(signaturePrefix);
        assertTrue(signaturePrefix + " not found in " + fileName, sigIdx >= 0);

        int openBrace = src.indexOf('{', sigIdx);
        assertTrue(signaturePrefix + " opening brace not found in " + fileName, openBrace >= 0);

        int depth = 0;
        int endBrace = -1;
        for (int i = openBrace; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    endBrace = i;
                    break;
                }
            }
        }
        assertTrue(signaturePrefix + " closing brace not found in " + fileName, endBrace > openBrace);
        return src.substring(openBrace, endBrace + 1);
    }

    private static List<Path> listFilesWithExt(Path dir, String ext) throws IOException {
        if (!Files.isDirectory(dir)) return Collections.emptyList();
        List<Path> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(ext))
                    .sorted()
                    .forEach(out::add);
        }
        return out;
    }

    private static List<Path> listAllFiles(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return Collections.emptyList();
        List<Path> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.filter(Files::isRegularFile).sorted().forEach(out::add);
        }
        return out;
    }

    /**
     * Lexes Java source to extract string literals while ignoring line comments,
     * block comments, and character literals.
     */
    private static List<String> extractJavaStringLiterals(String src) {
        List<String> out = new ArrayList<>();
        int n = src.length();
        int i = 0;
        while (i < n) {
            char c = src.charAt(i);
            // Line comment
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                i += 2;
                while (i < n && src.charAt(i) != '\n') i++;
                continue;
            }
            // Block comment
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < n && !(src.charAt(i) == '*' && src.charAt(i + 1) == '/')) i++;
                i += 2;
                continue;
            }
            // Char literal
            if (c == '\'') {
                i++;
                while (i < n) {
                    char ch = src.charAt(i++);
                    if (ch == '\\' && i < n) {
                        i++;
                    } else if (ch == '\'') {
                        break;
                    }
                }
                continue;
            }
            // Text block ("""...""")
            if (c == '"' && i + 2 < n && src.charAt(i + 1) == '"' && src.charAt(i + 2) == '"') {
                i += 3;
                StringBuilder sb = new StringBuilder();
                while (i < n) {
                    if (src.charAt(i) == '"' && i + 2 < n
                            && src.charAt(i + 1) == '"' && src.charAt(i + 2) == '"') {
                        i += 3;
                        break;
                    }
                    sb.append(src.charAt(i++));
                }
                out.add(sb.toString());
                continue;
            }
            // Standard string literal
            if (c == '"') {
                i++;
                StringBuilder sb = new StringBuilder();
                while (i < n) {
                    char ch = src.charAt(i++);
                    if (ch == '\\' && i < n) {
                        sb.append(ch).append(src.charAt(i++));
                    } else if (ch == '"') {
                        break;
                    } else {
                        sb.append(ch);
                    }
                }
                out.add(sb.toString());
                continue;
            }
            i++;
        }
        return out;
    }

    private static void assertTrue(String message, boolean condition) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertNull(String message, Object value) {
        if (value != null) {
            throw new AssertionError(message + " (was: " + value + ")");
        }
    }

    private static void assertEquals(String label, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(label + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static boolean isDescendantOf(Element child, Element ancestor) {
        Node cur = child.getParentNode();
        while (cur != null) {
            if (cur == ancestor) {
                return true;
            }
            cur = cur.getParentNode();
        }
        return false;
    }

    private static final class ProcessResult {
        final int exitCode;
        final String stdout;
        final String stderr;

        ProcessResult(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
        }
    }

    private void ensureVisualAuditCompiled() throws Exception {
        if (visualAuditClassesDir != null) {
            return;
        }
        Path auditSrc = repoRoot.resolve("tests/java/PixelVisualAudit.java");
        assertTrue("PixelVisualAudit.java must exist at " + auditSrc, Files.isRegularFile(auditSrc));

        visualAuditWorkDir = Files.createTempDirectory("rex-visual-audit-test-");
        visualAuditClassesDir = visualAuditWorkDir.resolve("classes");
        Files.createDirectories(visualAuditClassesDir);

        Path javaHome = Paths.get(System.getProperty("java.home"));
        Path javacBin = javaHome.resolve("bin/javac");
        if (!Files.isExecutable(javacBin) && javaHome.getParent() != null) {
            javacBin = javaHome.getParent().resolve("bin/javac");
        }
        assertTrue("javac binary must be executable under java.home (" + javaHome + ")",
                Files.isExecutable(javacBin));

        ProcessResult compileRes = runCommand(Arrays.asList(
                javacBin.toString(),
                "--release", "17",
                "-Xlint:deprecation",
                "-Werror",
                "-d", visualAuditClassesDir.toString(),
                auditSrc.toString()));
        assertEquals("PixelVisualAudit.java javac exit code (stderr=" + compileRes.stderr + ")",
                0, compileRes.exitCode);
    }

    private void cleanupVisualAuditWorkDir() {
        if (visualAuditWorkDir == null || !Files.exists(visualAuditWorkDir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(visualAuditWorkDir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private Path writeTempFile(String name, String content) throws IOException {
        Path p = visualAuditWorkDir.resolve(name);
        Files.writeString(p, content, StandardCharsets.UTF_8);
        return p;
    }

    private Path writeSyntheticOledPng(String name, int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = 0xFF000000; // OP-XY pure OLED carbon
                if (y >= 24 && y < 44 && x >= 24 && x < w - 24) {
                    argb = 0xFFF2F1ED; // te_bone header strip
                } else if (y >= 60 && y < 120 && x >= 24 && x < w - 24) {
                    argb = 0xFF242424; // te_deck card
                } else if (y >= 76 && y < 104 && x >= 40 && x < 120) {
                    argb = 0xFFFF4500; // te_orange trigger
                } else if (y >= 140 && y < 170 && x >= 24 && x < 160) {
                    argb = 0xFF7890A8; // te_host_node3
                } else if (y >= 140 && y < 170 && x >= 180 && x < 300) {
                    argb = 0xFF2EBD6E; // te_host_node1
                }
                img.setRGB(x, y, argb);
            }
        }
        Path p = visualAuditWorkDir.resolve(name);
        ImageIO.write(img, "png", p.toFile());
        return p;
    }

    private Path writeSolidPng(String name, int w, int h, int argb) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                img.setRGB(x, y, argb);
            }
        }
        Path p = visualAuditWorkDir.resolve(name);
        ImageIO.write(img, "png", p.toFile());
        return p;
    }

    private Path writeWashoutPng(String name, int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = 0xFFD8D8D8; // washed-out light gray curtain
                if (y >= 20 && y < 40 && x >= 20 && x < 120) {
                    argb = 0xFF141414;
                } else if (y >= 60 && y < 80 && x >= 20 && x < 120) {
                    argb = 0xFFFF4500;
                } else if (y >= 100 && y < 120 && x >= 20 && x < 120) {
                    argb = 0xFF7890A8;
                }
                img.setRGB(x, y, argb);
            }
        }
        Path p = visualAuditWorkDir.resolve(name);
        ImageIO.write(img, "png", p.toFile());
        return p;
    }

    private ProcessResult runVisualAudit(String... auditArgs) throws Exception {
        Path javaBin = Paths.get(System.getProperty("java.home")).resolve("bin/java");
        List<String> cmd = new ArrayList<>();
        cmd.add(javaBin.toString());
        cmd.add("-Djava.awt.headless=true");
        cmd.add("-cp");
        cmd.add(visualAuditClassesDir.toString());
        cmd.add("PixelVisualAudit");
        cmd.addAll(Arrays.asList(auditArgs));
        return runCommand(cmd);
    }

    private static ProcessResult runCommand(List<String> cmd) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        Process proc = pb.start();
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        Thread errReader = new Thread(() -> copyStream(proc.getErrorStream(), errBuf));
        errReader.start();
        copyStream(proc.getInputStream(), outBuf);
        errReader.join();
        int rc = proc.waitFor();

        return new ProcessResult(
                rc,
                outBuf.toString(StandardCharsets.UTF_8).trim(),
                errBuf.toString(StandardCharsets.UTF_8).trim());
    }

    private void testThemePackRegistrySuite() throws Exception {
        Path testSrc = repoRoot.resolve("tests/java/ThemePackRegistryTest.java");
        assertTrue("ThemePackRegistryTest.java must exist at " + testSrc, Files.isRegularFile(testSrc));

        Path workDir = Files.createTempDirectory("rex-theme-test-");
        try {
            Path classesDir = workDir.resolve("classes");
            Files.createDirectories(classesDir);

            Path javaHome = Paths.get(System.getProperty("java.home"));
            Path javacBin = javaHome.resolve("bin/javac");
            if (!Files.isExecutable(javacBin) && javaHome.getParent() != null) {
                javacBin = javaHome.getParent().resolve("bin/javac");
            }
            Path javaBin = javaHome.resolve("bin/java");
            if (!Files.isExecutable(javaBin) && javaHome.getParent() != null) {
                javaBin = javaHome.getParent().resolve("bin/java");
            }
            String cp = System.getProperty("java.class.path");

            ProcessResult compileRes = runCommand(Arrays.asList(
                    javacBin.toString(),
                    "--release", "17",
                    "-Xlint:deprecation",
                    "-Werror",
                    "-classpath", cp,
                    "-d", classesDir.toString(),
                    testSrc.toString()));
            assertEquals("ThemePackRegistryTest.java javac exit code (stderr=" + compileRes.stderr + ")",
                    0, compileRes.exitCode);

            ProcessResult runRes = runCommand(Arrays.asList(
                    javaBin.toString(),
                    "-Djava.awt.headless=true",
                    "-cp", classesDir + System.getProperty("path.separator") + cp,
                    "ThemePackRegistryTest"));
            for (String line : runRes.stdout.split("\n")) {
                if (line.startsWith("PASS ") || line.startsWith("FAIL ")) {
                    System.out.println("  " + line);
                }
            }
            assertEquals("ThemePackRegistryTest exit code (out=" + runRes.stdout
                    + ", err=" + runRes.stderr + ")", 0, runRes.exitCode);
            assertTrue("ThemePackRegistryTest summary must report failed:0 (out=" + runRes.stdout + ")",
                    runRes.stdout.contains("\"failed\":0"));
        } finally {
            try (Stream<Path> walk = Files.walk(workDir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {}
                });
            } catch (IOException ignored) {}
        }
    }

    private void testResizeCoalescerSuite() throws Exception {
        Path testSrc = repoRoot.resolve("tests/ResizeCoalescerTest.java");
        assertTrue("ResizeCoalescerTest.java must exist at " + testSrc, Files.isRegularFile(testSrc));

        Path workDir = Files.createTempDirectory("rex-resize-test-");
        try {
            Path classesDir = workDir.resolve("classes");
            Files.createDirectories(classesDir);

            Path javaHome = Paths.get(System.getProperty("java.home"));
            Path javacBin = javaHome.resolve("bin/javac");
            if (!Files.isExecutable(javacBin) && javaHome.getParent() != null) {
                javacBin = javaHome.getParent().resolve("bin/javac");
            }
            Path javaBin = javaHome.resolve("bin/java");
            if (!Files.isExecutable(javaBin) && javaHome.getParent() != null) {
                javaBin = javaHome.getParent().resolve("bin/java");
            }
            String cp = System.getProperty("java.class.path");

            ProcessResult compileRes = runCommand(Arrays.asList(
                    javacBin.toString(),
                    "--release", "17",
                    "-Xlint:deprecation",
                    "-Werror",
                    "-classpath", cp,
                    "-d", classesDir.toString(),
                    testSrc.toString()));
            assertEquals("ResizeCoalescerTest.java javac exit code (stderr=" + compileRes.stderr + ")",
                    0, compileRes.exitCode);

            ProcessResult runRes = runCommand(Arrays.asList(
                    javaBin.toString(),
                    "-Djava.awt.headless=true",
                    "-cp", classesDir + System.getProperty("path.separator") + cp,
                    "ResizeCoalescerTest"));
            for (String line : runRes.stdout.split("\n")) {
                if (line.startsWith("PASS ") || line.startsWith("FAIL ")) {
                    System.out.println("  " + line);
                }
            }
            assertEquals("ResizeCoalescerTest exit code (out=" + runRes.stdout
                    + ", err=" + runRes.stderr + ")", 0, runRes.exitCode);
            assertTrue("ResizeCoalescerTest summary must report failed:0 (out=" + runRes.stdout + ")",
                    runRes.stdout.contains("\"failed\":0"));
        } finally {
            try (Stream<Path> walk = Files.walk(workDir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {}
                });
            } catch (IOException ignored) {}
        }
    }

    private static void copyStream(InputStream in, ByteArrayOutputStream out) {
        byte[] buf = new byte[4096];
        try {
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
        } catch (IOException ignored) {
        }
    }
}
