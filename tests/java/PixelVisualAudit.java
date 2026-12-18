import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * Pure-Java exhaustive visual & geometry auditor for Rex Android (Pixel 9 Pro Fold).
 *
 * <p>Zero external dependencies (standard JDK 17+ {@code javax.imageio.ImageIO} and
 * {@code javax.xml.parsers.DocumentBuilder}). Supports two composable audit modes:
 * <ul>
 *   <li>Mode 1 ({@code --xml <path> --width <W> --height <H> --density <DPI>}):
 *       Exhaustive {@code uiautomator} XML geometry audit checking zero clipping,
 *       generalized pairwise interactive sibling overlap ({@code area > 4px^2}),
 *       explicit semantic non-overlap guards, DPI-scaled minimum touch-target gates
 *       ({@code >= 24dp} interactive, {@code >= 32dp} square circular icon buttons),
 *       and Swiss {@code launcher_dock} horizontal alignment ({@code <= 4px}).</li>
 *   <li>Mode 2 ({@code --png <path> --width <W> --height <H> [--expect-oled]}):
 *       PNG dimension check, luminance &amp; OLED dark-pixel fraction ({@code luma <= 18}),
 *       quantized color entropy / blank-screen detection, and optional
 *       {@code oled_dark_ratio >= 0.35} OP-XY OLED foreground guard.</li>
 * </ul>
 */
public final class PixelVisualAudit {

    private static final String DEFAULT_PACKAGE = "ch.onixresearch.rexbridge";
    private static final int DEFAULT_DENSITY_DPI = 390;
    private static final long PAIRWISE_OVERLAP_AREA_THRESHOLD_PX2 = 4L;
    private static final int DOCK_ALIGNMENT_TOLERANCE_PX = 4;
    private static final int CIRCULAR_SQUARE_TOLERANCE_PX = 4;
    private static final double MIN_TOUCH_TARGET_DP = 24.0;
    private static final double MIN_CIRCULAR_ICON_DP = 32.0;
    private static final double OLED_DARK_LUMA_MAX = 18.0;
    private static final double MIN_OLED_DARK_RATIO = 0.35;

    private static final Pattern BOUNDS_PATTERN =
            Pattern.compile("^\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]$");

    private static final Set<String> CIRCULAR_ICON_IDS = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList(
                    "launcher_btn_airplay",
                    "launcher_btn_customize",
                    "session_btn_voice",
                    "session_btn_camera",
                    "session_btn_back"
            )));

    private static final Set<String> RESIZE_HANDLE_IDS = Collections.unmodifiableSet(new HashSet<>(
            Collections.singletonList("session_split_divider")));

    private static final String[][] SEMANTIC_NON_OVERLAP_PAIRS = new String[][] {
            { "session_smart_chips_scroll", "session_ghostty_view" },
            { "session_btn_camera", "session_keybar_scroll" },
            { "launcher_btn_airplay", "launcher_btn_customize" }
    };

    private static final class Bounds {
        final int x1;
        final int y1;
        final int x2;
        final int y2;

        Bounds(int x1, int y1, int x2, int y2) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
        }

        int width() {
            return x2 - x1;
        }

        int height() {
            return y2 - y1;
        }

        boolean isNonEmpty() {
            return x2 > x1 && y2 > y1;
        }

        long intersectionArea(Bounds other) {
            int ix1 = Math.max(this.x1, other.x1);
            int iy1 = Math.max(this.y1, other.y1);
            int ix2 = Math.min(this.x2, other.x2);
            int iy2 = Math.min(this.y2, other.y2);
            if (ix2 <= ix1 || iy2 <= iy1) {
                return 0L;
            }
            return (long) (ix2 - ix1) * (long) (iy2 - iy1);
        }

        @Override
        public String toString() {
            return "[" + x1 + "," + y1 + "][" + x2 + "," + y2 + "]";
        }
    }

    private static final class UiNode {
        final String shortId;
        final String label;
        final boolean clickable;
        final boolean visible;
        final Bounds bounds;

        UiNode(String shortId, String label, boolean clickable, boolean visible, Bounds bounds) {
            this.shortId = shortId;
            this.label = label;
            this.clickable = clickable;
            this.visible = visible;
            this.bounds = bounds;
        }
    }

    private static final class XmlAuditResult {
        int rexNodes = 0;
        int clickableChecked = 0;
        int clippingViolations = 0;
        int pairwiseOverlapViolations = 0;
        int semanticOverlapViolations = 0;
        int touchTargetViolations = 0;
        int dockChildren = 0;
        int dockAlignmentViolations = 0;
        int minTouchPx = 0;
        int minCircularPx = 0;
        int airplayCx = -1;
        int airplayCy = -1;
        final List<String> violations = new ArrayList<>();
    }

    private static final class PngAuditResult {
        int pngWidth = 0;
        int pngHeight = 0;
        double meanLuma = 0.0;
        double lumaStddev = 0.0;
        double oledDarkRatio = 0.0;
        int uniqueQuantizedColors = 0;
        boolean blankFrame = false;
        int pngViolations = 0;
        final List<String> violations = new ArrayList<>();
    }

    private PixelVisualAudit() {
    }

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");

        Path xmlPath = null;
        Path pngPath = null;
        int width = -1;
        int height = -1;
        int density = DEFAULT_DENSITY_DPI;
        boolean expectOled = false;
        boolean allowBlank = false;
        String targetPkg = DEFAULT_PACKAGE;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--xml":
                    xmlPath = Paths.get(requireNextArg(args, ++i, "--xml"));
                    break;
                case "--png":
                    pngPath = Paths.get(requireNextArg(args, ++i, "--png"));
                    break;
                case "--width":
                    width = parsePositiveInt(requireNextArg(args, ++i, "--width"), "--width");
                    break;
                case "--height":
                    height = parsePositiveInt(requireNextArg(args, ++i, "--height"), "--height");
                    break;
                case "--density":
                    density = parsePositiveInt(requireNextArg(args, ++i, "--density"), "--density");
                    break;
                case "--package":
                    targetPkg = requireNextArg(args, ++i, "--package");
                    break;
                case "--expect-oled":
                    expectOled = true;
                    break;
                case "--allow-blank":
                    allowBlank = true;
                    break;
                case "--help":
                case "-h":
                    printUsage();
                    System.exit(0);
                    return;
                default:
                    System.err.println("error: unknown argument: " + arg);
                    printUsage();
                    System.exit(2);
                    return;
            }
        }

        if (xmlPath == null && pngPath == null) {
            System.err.println("error: at least one of --xml or --png is required");
            printUsage();
            System.exit(2);
            return;
        }
        if (width <= 0 || height <= 0) {
            System.err.println("error: --width and --height must be positive integers");
            printUsage();
            System.exit(2);
            return;
        }

        List<String> allViolations = new ArrayList<>();
        XmlAuditResult xmlRes = null;
        PngAuditResult pngRes = null;

        if (xmlPath != null) {
            try {
                xmlRes = auditXml(xmlPath, width, height, density, targetPkg);
                allViolations.addAll(xmlRes.violations);
            } catch (Exception e) {
                xmlRes = new XmlAuditResult();
                String msg = "xml_parse_error: " + e.getMessage();
                xmlRes.violations.add(msg);
                allViolations.add(msg);
            }
        }

        if (pngPath != null) {
            try {
                pngRes = auditPng(pngPath, width, height, expectOled, allowBlank);
                allViolations.addAll(pngRes.violations);
            } catch (Exception e) {
                pngRes = new PngAuditResult();
                pngRes.pngViolations++;
                String msg = "png_read_error: " + e.getMessage();
                pngRes.violations.add(msg);
                allViolations.add(msg);
            }
        }

        for (String v : allViolations) {
            System.err.println("violation: " + v);
        }

        String mode = (xmlPath != null && pngPath != null) ? "combined"
                : (xmlPath != null ? "xml" : "png");
        boolean pass = allViolations.isEmpty();

        StringBuilder json = new StringBuilder(512);
        json.append('{');
        json.append("\"tool\":\"pixel-visual-audit\"");
        json.append(",\"mode\":\"").append(mode).append('"');
        json.append(",\"status\":\"").append(pass ? "pass" : "fail").append('"');
        json.append(",\"expected_width\":").append(width);
        json.append(",\"expected_height\":").append(height);
        json.append(",\"density_dpi\":").append(density);

        if (xmlRes != null) {
            int totalOverlaps = xmlRes.pairwiseOverlapViolations + xmlRes.semanticOverlapViolations;
            json.append(",\"xml_path\":\"").append(jsonEscape(xmlPath.toString())).append('"');
            json.append(",\"rex_nodes\":").append(xmlRes.rexNodes);
            json.append(",\"clickable_checked\":").append(xmlRes.clickableChecked);
            json.append(",\"min_touch_px\":").append(xmlRes.minTouchPx);
            json.append(",\"min_circular_px\":").append(xmlRes.minCircularPx);
            json.append(",\"clipping_violations\":").append(xmlRes.clippingViolations);
            json.append(",\"pairwise_overlap_violations\":").append(xmlRes.pairwiseOverlapViolations);
            json.append(",\"semantic_overlap_violations\":").append(xmlRes.semanticOverlapViolations);
            json.append(",\"overlap_violations\":").append(totalOverlaps);
            json.append(",\"touch_target_violations\":").append(xmlRes.touchTargetViolations);
            json.append(",\"dock_children\":").append(xmlRes.dockChildren);
            json.append(",\"dock_alignment_violations\":").append(xmlRes.dockAlignmentViolations);
            json.append(",\"airplay_cx\":").append(xmlRes.airplayCx);
            json.append(",\"airplay_cy\":").append(xmlRes.airplayCy);
        }

        if (pngRes != null) {
            json.append(",\"png_path\":\"").append(jsonEscape(pngPath.toString())).append('"');
            json.append(",\"png_width\":").append(pngRes.pngWidth);
            json.append(",\"png_height\":").append(pngRes.pngHeight);
            json.append(",\"expect_oled\":").append(expectOled);
            json.append(",\"mean_luma\":").append(String.format(Locale.US, "%.2f", pngRes.meanLuma));
            json.append(",\"luma_stddev\":").append(String.format(Locale.US, "%.2f", pngRes.lumaStddev));
            json.append(",\"oled_dark_ratio\":").append(String.format(Locale.US, "%.4f", pngRes.oledDarkRatio));
            json.append(",\"unique_quantized_colors\":").append(pngRes.uniqueQuantizedColors);
            json.append(",\"blank_frame\":").append(pngRes.blankFrame);
            json.append(",\"png_violations\":").append(pngRes.pngViolations);
        }

        json.append(",\"violation_count\":").append(allViolations.size());
        json.append(",\"violations\":[");
        for (int i = 0; i < allViolations.size(); i++) {
            if (i > 0) json.append(',');
            json.append('"').append(jsonEscape(allViolations.get(i))).append('"');
        }
        json.append("]}");

        System.out.println(json);
        if (!pass) {
            System.exit(1);
        }
    }

    private static XmlAuditResult auditXml(
            Path xmlPath, int screenW, int screenH, int densityDpi, String targetPkg) throws Exception {
        if (!Files.isRegularFile(xmlPath)) {
            throw new IOException("XML file not found: " + xmlPath);
        }

        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        try {
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception ignored) {
            // Best-effort hardening across JDK parser implementations
        }
        dbf.setNamespaceAware(false);
        DocumentBuilder builder = dbf.newDocumentBuilder();
        Document doc = builder.parse(xmlPath.toFile());

        XmlAuditResult res = new XmlAuditResult();
        res.minTouchPx = (int) Math.round(MIN_TOUCH_TARGET_DP * densityDpi / 160.0);
        res.minCircularPx = (int) Math.round(MIN_CIRCULAR_ICON_DP * densityDpi / 160.0);

        Map<String, List<UiNode>> nodesById = new HashMap<>();
        List<UiNode> dockChildren = new ArrayList<>();

        Element root = doc.getDocumentElement();
        if (root == null) {
            res.violations.add("xml_empty: missing root element");
            return res;
        }

        walkElement(root, "", screenW, screenH, targetPkg, res, nodesById, dockChildren);

        // Explicit semantic non-overlap guards
        for (String[] pair : SEMANTIC_NON_OVERLAP_PAIRS) {
            List<UiNode> groupA = nodesById.get(pair[0]);
            List<UiNode> groupB = nodesById.get(pair[1]);
            if (groupA == null || groupB == null) {
                continue;
            }
            for (UiNode a : groupA) {
                for (UiNode b : groupB) {
                    long area = a.bounds.intersectionArea(b.bounds);
                    if (area > 0L) {
                        res.semanticOverlapViolations++;
                        res.violations.add(String.format(Locale.US,
                                "semantic_overlap: %s %s vs %s %s (area=%dpx^2)",
                                pair[0], a.bounds, pair[1], b.bounds, area));
                    }
                }
            }
        }

        // Swiss horizontal dock alignment (<= 4px top delta, <= 4px height delta)
        res.dockChildren = dockChildren.size();
        if (dockChildren.size() >= 2) {
            int minTop = Integer.MAX_VALUE;
            int maxTop = Integer.MIN_VALUE;
            int minH = Integer.MAX_VALUE;
            int maxH = Integer.MIN_VALUE;
            for (UiNode child : dockChildren) {
                minTop = Math.min(minTop, child.bounds.y1);
                maxTop = Math.max(maxTop, child.bounds.y1);
                int h = child.bounds.height();
                minH = Math.min(minH, h);
                maxH = Math.max(maxH, h);
            }
            if (maxTop - minTop > DOCK_ALIGNMENT_TOLERANCE_PX) {
                res.dockAlignmentViolations++;
                res.violations.add(String.format(Locale.US,
                        "dock_alignment_top: launcher_dock top delta=%dpx (>%dpx, min=%d, max=%d)",
                        maxTop - minTop, DOCK_ALIGNMENT_TOLERANCE_PX, minTop, maxTop));
            }
            if (maxH - minH > DOCK_ALIGNMENT_TOLERANCE_PX) {
                res.dockAlignmentViolations++;
                res.violations.add(String.format(Locale.US,
                        "dock_alignment_height: launcher_dock height delta=%dpx (>%dpx, min=%d, max=%d)",
                        maxH - minH, DOCK_ALIGNMENT_TOLERANCE_PX, minH, maxH));
            }
        }

        // Expose launcher_btn_airplay center for live walkthrough tap automation
        List<UiNode> airplayNodes = nodesById.get("launcher_btn_airplay");
        if (airplayNodes != null && !airplayNodes.isEmpty()) {
            Bounds b = airplayNodes.get(0).bounds;
            res.airplayCx = (b.x1 + b.x2) / 2;
            res.airplayCy = (b.y1 + b.y2) / 2;
        }

        return res;
    }

    private static void walkElement(
            Element container,
            String containerShortId,
            int screenW,
            int screenH,
            String targetPkg,
            XmlAuditResult res,
            Map<String, List<UiNode>> nodesById,
            List<UiNode> dockChildren) {

        List<UiNode> clickableSiblings = new ArrayList<>();
        int childIndex = 0;

        for (Node child = container.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            Element el = (Element) child;
            if (!"node".equals(el.getTagName())) {
                walkElement(el, "", screenW, screenH, targetPkg, res, nodesById, dockChildren);
                continue;
            }

            childIndex++;
            String nodePkg = el.getAttribute("package");
            String rid = el.getAttribute("resource-id");
            String sid = shortId(rid);
            String text = el.getAttribute("text");
            String desc = el.getAttribute("content-desc");
            String cls = el.getAttribute("class");
            boolean clickable = "true".equalsIgnoreCase(el.getAttribute("clickable"));
            String visAttr = el.getAttribute("visible-to-user");
            boolean visible = !"false".equalsIgnoreCase(visAttr);
            Bounds bounds = parseBounds(el.getAttribute("bounds"));

            String label = buildNodeLabel(sid, text, desc, cls, childIndex);

            if (targetPkg.equals(nodePkg)) {
                res.rexNodes++;

                if (visible && bounds != null) {
                    UiNode uiNode = new UiNode(sid, label, clickable, visible, bounds);

                    if (bounds.isNonEmpty()) {
                        if (!sid.isEmpty()) {
                            nodesById.computeIfAbsent(sid, k -> new ArrayList<>()).add(uiNode);
                        }
                        if ("launcher_dock".equals(containerShortId)) {
                            dockChildren.add(uiNode);
                        }
                    }

                    if (clickable) {
                        res.clickableChecked++;

                        // 1. Clipping / off-screen check
                        boolean clipped = bounds.x1 < 0 || bounds.y1 < 0
                                || bounds.x2 <= bounds.x1 || bounds.y2 <= bounds.y1
                                || bounds.x2 > screenW || bounds.y2 > screenH;
                        if (clipped) {
                            res.clippingViolations++;
                            res.violations.add(String.format(Locale.US,
                                    "clipping: %s bounds=%s outside %dx%d",
                                    label, bounds, screenW, screenH));
                        }

                        // 4. DPI-scaled minimum touch-target size gate
                        if (bounds.isNonEmpty()) {
                            int w = bounds.width();
                            int h = bounds.height();
                            if (CIRCULAR_ICON_IDS.contains(sid)) {
                                boolean tooSmall = w < res.minCircularPx || h < res.minCircularPx;
                                boolean notSquare = Math.abs(w - h) > CIRCULAR_SQUARE_TOLERANCE_PX;
                                if (tooSmall || notSquare) {
                                    res.touchTargetViolations++;
                                    res.violations.add(String.format(Locale.US,
                                            "circular_touch_target: %s size=%dx%dpx (min=%dpx square, |w-h|<=%dpx)",
                                            label, w, h, res.minCircularPx, CIRCULAR_SQUARE_TOLERANCE_PX));
                                }
                            } else if (RESIZE_HANDLE_IDS.contains(sid)) {
                                if (h < res.minTouchPx) {
                                    res.touchTargetViolations++;
                                    res.violations.add(String.format(Locale.US,
                                            "touch_target: %s height=%dpx (min=%dpx for 24dp)",
                                            label, h, res.minTouchPx));
                                }
                            } else if (w < res.minTouchPx || h < res.minTouchPx) {
                                res.touchTargetViolations++;
                                res.violations.add(String.format(Locale.US,
                                        "touch_target: %s size=%dx%dpx (min=%dpx for 24dp)",
                                        label, w, h, res.minTouchPx));
                            }

                            clickableSiblings.add(uiNode);
                        }
                    }
                }
            }

            walkElement(el, sid, screenW, screenH, targetPkg, res, nodesById, dockChildren);
        }

        // 2. Generalized pairwise interactive sibling overlap detection (> 4px^2)
        if (clickableSiblings.size() >= 2) {
            String parentLabel = containerShortId.isEmpty()
                    ? ("<" + container.getTagName() + ">")
                    : containerShortId;
            for (int i = 0; i < clickableSiblings.size(); i++) {
                UiNode a = clickableSiblings.get(i);
                for (int j = i + 1; j < clickableSiblings.size(); j++) {
                    UiNode b = clickableSiblings.get(j);
                    long area = a.bounds.intersectionArea(b.bounds);
                    if (area > PAIRWISE_OVERLAP_AREA_THRESHOLD_PX2) {
                        res.pairwiseOverlapViolations++;
                        res.violations.add(String.format(Locale.US,
                                "pairwise_sibling_overlap: parent=%s %s %s vs %s %s (area=%dpx^2 > %dpx^2)",
                                parentLabel, a.label, a.bounds, b.label, b.bounds,
                                area, PAIRWISE_OVERLAP_AREA_THRESHOLD_PX2));
                    }
                }
            }
        }
    }

    private static PngAuditResult auditPng(
            Path pngPath, int expectedW, int expectedH, boolean expectOled, boolean allowBlank) throws IOException {
        if (!Files.isRegularFile(pngPath)) {
            throw new IOException("PNG file not found: " + pngPath);
        }

        BufferedImage img = ImageIO.read(pngPath.toFile());
        if (img == null) {
            throw new IOException("Unable to decode PNG image: " + pngPath);
        }

        PngAuditResult res = new PngAuditResult();
        int w = img.getWidth();
        int h = img.getHeight();
        res.pngWidth = w;
        res.pngHeight = h;

        if (w != expectedW || h != expectedH) {
            res.pngViolations++;
            res.violations.add(String.format(Locale.US,
                    "png_dimensions: actual=%dx%d expected=%dx%d",
                    w, h, expectedW, expectedH));
        }

        if (w <= 0 || h <= 0) {
            res.blankFrame = true;
            res.pngViolations++;
            res.violations.add("png_empty: zero-area image");
            return res;
        }

        long totalPixels = (long) w * (long) h;
        long oledDarkPixels = 0L;
        double sumLuma = 0.0;
        double sumLumaSq = 0.0;
        boolean[] quantizedSeen = new boolean[4096];
        int uniqueColors = 0;

        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            img.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0; x < w; x++) {
                int argb = row[x];
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;

                double luma = 0.2126 * r + 0.7152 * g + 0.0722 * b;
                sumLuma += luma;
                sumLumaSq += luma * luma;
                if (luma <= OLED_DARK_LUMA_MAX) {
                    oledDarkPixels++;
                }

                int q = ((r >>> 4) << 8) | ((g >>> 4) << 4) | (b >>> 4);
                if (!quantizedSeen[q]) {
                    quantizedSeen[q] = true;
                    uniqueColors++;
                }
            }
        }

        double meanLuma = sumLuma / totalPixels;
        double variance = Math.max(0.0, (sumLumaSq / totalPixels) - (meanLuma * meanLuma));
        double stddev = Math.sqrt(variance);
        double oledRatio = (double) oledDarkPixels / totalPixels;

        res.meanLuma = meanLuma;
        res.lumaStddev = stddev;
        res.oledDarkRatio = oledRatio;
        res.uniqueQuantizedColors = uniqueColors;
        res.blankFrame = (uniqueColors <= 1) || (uniqueColors <= 2 && stddev < 1.0);

        if (res.blankFrame && !allowBlank) {
            res.pngViolations++;
            res.violations.add(String.format(Locale.US,
                    "png_blank_frame: unique_quantized_colors=%d luma_stddev=%.2f mean_luma=%.2f",
                    uniqueColors, stddev, meanLuma));
        }

        if (expectOled && oledRatio < MIN_OLED_DARK_RATIO) {
            res.pngViolations++;
            res.violations.add(String.format(Locale.US,
                    "png_oled_washout: oled_dark_ratio=%.4f (< %.2f, mean_luma=%.2f)",
                    oledRatio, MIN_OLED_DARK_RATIO, meanLuma));
        }

        return res;
    }

    private static Bounds parseBounds(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        Matcher m = BOUNDS_PATTERN.matcher(raw.trim());
        if (!m.matches()) {
            return null;
        }
        return new Bounds(
                Integer.parseInt(m.group(1)),
                Integer.parseInt(m.group(2)),
                Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(4)));
    }

    private static String shortId(String rid) {
        if (rid == null || rid.isEmpty()) {
            return "";
        }
        int idx = rid.indexOf(":id/");
        if (idx >= 0) {
            return rid.substring(idx + 4);
        }
        return rid;
    }

    private static String buildNodeLabel(
            String sid, String text, String desc, String cls, int childIndex) {
        if (sid != null && !sid.isEmpty()) {
            return sid;
        }
        if (text != null && !text.isEmpty()) {
            String t = text.length() > 24 ? text.substring(0, 24) : text;
            return "text=\"" + t + "\"";
        }
        if (desc != null && !desc.isEmpty()) {
            String d = desc.length() > 24 ? desc.substring(0, 24) : desc;
            return "desc=\"" + d + "\"";
        }
        if (cls != null && !cls.isEmpty()) {
            int dot = cls.lastIndexOf('.');
            String simple = dot >= 0 ? cls.substring(dot + 1) : cls;
            return simple + "#" + childIndex;
        }
        return "node#" + childIndex;
    }

    private static String requireNextArg(String[] args, int idx, String flag) {
        if (idx >= args.length) {
            System.err.println("error: " + flag + " requires a value");
            System.exit(2);
        }
        return args[idx];
    }

    private static int parsePositiveInt(String val, String flag) {
        try {
            int parsed = Integer.parseInt(val);
            if (parsed <= 0) {
                throw new NumberFormatException("must be > 0");
            }
            return parsed;
        } catch (NumberFormatException e) {
            System.err.println("error: invalid integer for " + flag + ": " + val);
            System.exit(2);
            return -1;
        }
    }

    private static String jsonEscape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '"': sb.append("\\\""); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(Locale.US, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    private static void printUsage() {
        System.err.println("Usage: java PixelVisualAudit "
                + "[--xml <path>] [--png <path>] --width <W> --height <H> "
                + "[--density <DPI>] [--expect-oled] [--package <pkg>]");
    }
}
