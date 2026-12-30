package online.soovee.tv;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * A logo drawn in SVG, as far as the logos of the collection go: groups, transforms, cuttings, and shapes of one colour or a gradient.
 * Whatever else is met refuses the whole picture, so that half a logo is never shown.
 */
final class DrawnLogo {
    interface Pen {
        void move(float x, float y);
        void line(float x, float y);
        void curve(float x1, float y1, float x2, float y2, float x, float y);
        void close();
    }

    /** The path with the numbers already in the picture's own units, from its left top corner. */
    record Shape(String path, float[] by, int color, boolean evenOdd, Gradient gradient, List<Shape> within) {
        void draw(Pen pen) { trace(path, by, pen); }
    }

    /** Colours along a line (x1, y1, x2, y2), or round a centre (x, y, radius). */
    record Gradient(boolean round, float[] from, float[] by, int[] colors, float[] stops) { }

    /** What the elements inside take over from those around them. */
    private record Look(float[] by, int color, Gradient gradient, boolean evenOdd, List<Shape> within) { }

    private static final Pattern RULE = Pattern.compile("([^{}]+)\\{([^{}]*)\\}"), LINK = Pattern.compile("url\\(#([^)]+)\\)"),
            FLAGGED = Pattern.compile("\\s*,?\\s*(" + "[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?" + ")");
    private static final Pattern NUMBER = Pattern.compile("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?"), STEP = Pattern.compile("([a-zA-Z])([^a-df-zA-DF-Z]*)"),
            TRANSFORM = Pattern.compile("(\\w+)\\s*\\(([^)]*)\\)");

    final float width, height;
    final List<Shape> shapes = new ArrayList<>();
    private final Map<String, Element> named = new HashMap<>();
    /** The style sheet: what each class sets. */
    private final Map<String, String> classes = new HashMap<>();

    private DrawnLogo(float width, float height) {
        this.width = width;
        this.height = height;
    }

    static DrawnLogo read(byte[] svg) throws IOException {
        try {
            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            builder.setErrorHandler(null);
            // Nothing outside the file is ever fetched.
            builder.setEntityResolver((name, system) -> new InputSource(new StringReader("")));
            Element root = builder.parse(new ByteArrayInputStream(svg)).getDocumentElement();
            float[] box = numbers(root.getAttribute("viewBox"));
            if (box.length == 0) {
                float[] wide = numbers(root.getAttribute("width")), high = numbers(root.getAttribute("height"));
                if (wide.length == 1 && high.length == 1) box = new float[]{0, 0, wide[0], high[0]};
            }
            if (!root.getTagName().equals("svg") || box.length != 4 || !(box[2] > 0) || !(box[3] > 0)) throw new IOException("svg: no size");
            DrawnLogo logo = new DrawnLogo(box[2], box[3]);
            NodeList all = root.getElementsByTagName("*");
            for (int i = 0; i < all.getLength(); i++) {
                Element one = (Element) all.item(i);
                if (!one.getAttribute("id").isEmpty()) logo.named.put(one.getAttribute("id"), one);
                if (one.getTagName().equals("style")) logo.sheet(one.getTextContent());
            }
            logo.walk(root, new Look(new float[]{1, 0, 0, 1, -box[0], -box[1]}, 0xFF000000, null, false, List.of()));
            if (logo.shapes.isEmpty()) throw new IOException("svg: empty");
            return logo;
        } catch (IOException told) {
            throw told;
        } catch (Exception bad) {
            throw new IOException("svg: " + bad.getMessage());
        }
    }

    private void sheet(String text) throws IOException {
        Matcher rule = RULE.matcher(text.replaceAll("(?s)/\\*.*?\\*/", ""));
        while (rule.find()) for (String to : rule.group(1).split(",")) {
            if (!to.trim().matches("\\.[\\w-]+")) throw new IOException("svg: style " + to.trim());
            classes.merge(to.trim().substring(1), rule.group(2), (old, more) -> old + ";" + more);
        }
    }

    /** What is set for the element itself: its own style goes before the sheet, and that before the attribute. */
    private String set(Element one, String what) {
        StringBuilder rules = new StringBuilder();
        for (String name : one.getAttribute("class").trim().split("\\s+")) rules.append(classes.getOrDefault(name, "")).append(';');
        String found = one.getAttribute(what).trim();
        for (String part : rules.append(one.getAttribute("style")).toString().split(";")) {
            String[] rule = part.split(":", 2);
            if (rule.length == 2 && rule[0].trim().equals(what)) found = rule[1].trim();
        }
        return found;
    }

    private void walk(Element in, Look look) throws IOException {
        for (Node node = in.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element one)) continue;
            String tag = one.getTagName();
            // What is only referred to is read when somebody refers to it.
            if (tag.matches("style|title|desc|metadata|defs|clipPath|linearGradient|radialGradient") || tag.startsWith("sodipodi:")) continue;
            Look here = look(one, look);
            if (tag.equals("g")) {
                walk(one, here);
                continue;
            }
            String path = outline(one);
            trace(path, here.by, NOTHING);
            if (here.color != 0) shapes.add(new Shape(path, here.by, here.color, here.evenOdd, here.gradient, here.within));
        }
    }

    private static String outline(Element one) throws IOException {
        switch (one.getTagName()) {
            case "path": return one.getAttribute("d");
            case "polygon": return "M" + one.getAttribute("points") + "z";
            case "rect":
                if (!one.getAttribute("rx").isEmpty() || !one.getAttribute("ry").isEmpty()) throw new IOException("svg: round rect");
                float x = number(one, "x", 0), y = number(one, "y", 0), w = number(one, "width", 0), h = number(one, "height", 0);
                return "M" + x + " " + y + "h" + w + "v" + h + "h" + -w + "z";
            default: throw new IOException("svg: " + one.getTagName());
        }
    }

    private static float number(Element one, String what, float otherwise) {
        float[] n = numbers(one.getAttribute(what));
        return n.length == 0 ? otherwise : n[0];
    }

    private Look look(Element one, Look around) throws IOException {
        for (String no : new String[]{"stroke", "opacity", "fill-opacity", "mask", "filter"}) {
            String set = set(one, no);
            if (!set.isEmpty() && !set.equals("none") && !set.equals("1")) throw new IOException("svg: " + no);
        }
        float[] by = transform(one.getAttribute("transform"), around.by);
        String fill = set(one, "fill"), rule = set(one, "fill-rule"), clip = set(one, "clip-path");
        int color = around.color;
        Gradient gradient = around.gradient;
        Matcher link = LINK.matcher(fill);
        if (link.matches()) {
            gradient = gradient(named.get(link.group(1)), by);
            color = 0xFF000000;
        } else if (!fill.isEmpty()) {
            gradient = null;
            color = color(fill);
        }
        List<Shape> within = around.within;
        if (!clip.isEmpty() && !clip.equals("none")) {
            within = new ArrayList<>(within);
            within.add(cutting(clip, by));
        }
        return new Look(by, color, gradient, rule.isEmpty() ? around.evenOdd : rule.equals("evenodd"), within);
    }

    private Shape cutting(String clip, float[] by) throws IOException {
        Matcher link = LINK.matcher(clip);
        Element from = link.matches() ? named.get(link.group(1)) : null, only = null;
        if (from == null || !from.getTagName().equals("clipPath") || from.getAttribute("clipPathUnits").equals("objectBoundingBox")) throw new IOException("svg: clip-path");
        for (Node node = from.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element one)) continue;
            if (only != null) throw new IOException("svg: more to cut by");
            only = one;
        }
        if (only == null) throw new IOException("svg: nothing to cut by");
        String path = outline(only);
        float[] here = transform(only.getAttribute("transform"), transform(from.getAttribute("transform"), by));
        trace(path, here, NOTHING);
        return new Shape(path, here, 0xFF000000, set(only, "clip-rule").equals("evenodd"), null, List.of());
    }

    private Gradient gradient(Element one, float[] by) throws IOException {
        if (one == null || !one.getTagName().matches("(linear|radial)Gradient")) throw new IOException("svg: no such colour");
        boolean round = one.getTagName().startsWith("r");
        if (!one.getAttribute("gradientUnits").equals("userSpaceOnUse") || !one.getAttribute("fx").isEmpty() || !one.getAttribute("fy").isEmpty()
                || !one.getAttribute("spreadMethod").matches("|pad")) throw new IOException("svg: gradient");
        Element source = one;
        if (one.getElementsByTagName("stop").getLength() == 0) source = named.get(one.getAttribute("xlink:href").replaceFirst("^#", ""));
        NodeList list = source == null ? null : source.getElementsByTagName("stop");
        if (list == null || list.getLength() < 2) throw new IOException("svg: no stops");
        int[] colors = new int[list.getLength()];
        float[] stops = new float[colors.length];
        for (int i = 0; i < colors.length; i++) {
            Element stop = (Element) list.item(i);
            if (!set(stop, "stop-opacity").matches("|1")) throw new IOException("svg: stop-opacity");
            colors[i] = color(set(stop, "stop-color"));
            stops[i] = number(stop, "offset", 0) / (stop.getAttribute("offset").endsWith("%") ? 100 : 1);
            if (stops[i] < 0 || stops[i] > 1 || i > 0 && stops[i] < stops[i - 1]) throw new IOException("svg: stops");
        }
        float[] from = round ? new float[]{number(one, "cx", width / 2), number(one, "cy", height / 2), number(one, "r", 0)}
                : new float[]{number(one, "x1", 0), number(one, "y1", 0), number(one, "x2", width), number(one, "y2", 0)};
        if (round && !(from[2] > 0)) throw new IOException("svg: radius");
        return new Gradient(round, from, transform(one.getAttribute("gradientTransform"), by), colors, stops);
    }

    private static int color(String fill) throws IOException {
        if (fill.equals("none")) return 0;
        if (fill.equals("white")) return 0xFFFFFFFF;
        if (fill.equals("black")) return 0xFF000000;
        if (fill.matches("#[0-9a-fA-F]{6}")) return 0xFF000000 | Integer.parseInt(fill.substring(1), 16);
        if (fill.matches("#[0-9a-fA-F]{3}")) return 0xFF000000 | Integer.parseInt(fill.replaceAll("#?(\\w)", "$1$1"), 16);
        throw new IOException("svg: colour " + fill);
    }

    private static float[] transform(String text, float[] by) throws IOException {
        Matcher each = TRANSFORM.matcher(text);
        while (each.find()) {
            float[] n = numbers(each.group(2)), m;
            switch (each.group(1)) {
                case "matrix": m = n; break;
                case "translate": m = new float[]{1, 0, 0, 1, n[0], n.length > 1 ? n[1] : 0}; break;
                case "scale": m = new float[]{n[0], 0, 0, n.length > 1 ? n[1] : n[0], 0, 0}; break;
                default: throw new IOException("svg: " + each.group(1));
            }
            by = new float[]{by[0] * m[0] + by[2] * m[1], by[1] * m[0] + by[3] * m[1], by[0] * m[2] + by[2] * m[3], by[1] * m[2] + by[3] * m[3],
                    by[0] * m[4] + by[2] * m[5] + by[4], by[1] * m[4] + by[3] * m[5] + by[5]};
        }
        return by;
    }

    private static float[] numbers(String text) {
        List<Float> found = new ArrayList<>();
        Matcher number = NUMBER.matcher(text);
        while (number.find()) found.add(Float.parseFloat(number.group()));
        float[] all = new float[found.size()];
        for (int i = 0; i < all.length; i++) all[i] = found.get(i);
        return all;
    }

    private static final Pen NOTHING = new Pen() {
        @Override public void move(float x, float y) { }
        @Override public void line(float x, float y) { }
        @Override public void curve(float x1, float y1, float x2, float y2, float x, float y) { }
        @Override public void close() { }
    };

    private static void trace(String path, float[] m, Pen pen) {
        float x = 0, y = 0, startX = 0, startY = 0, lastX = 0, lastY = 0, bendX = 0, bendY = 0;
        char before = 0;
        Matcher step = STEP.matcher(path);
        while (step.find()) {
            char what = step.group(1).charAt(0), kind = Character.toLowerCase(what);
            boolean relative = what == kind;
            float[] n = kind == 'a' ? arcs(step.group(2)) : numbers(step.group(2));
            // A smooth curve goes on from the last one only when that was of its kind.
            if (before != 'q' && before != 't') {
                bendX = x;
                bendY = y;
            }
            before = kind;
            if (kind == 'z') {
                pen.close();
                x = startX;
                y = startY;
                lastX = x;
                lastY = y;
                continue;
            }
            int takes = "hv".indexOf(kind) >= 0 ? 1 : "mlt".indexOf(kind) >= 0 ? 2 : kind == 's' || kind == 'q' ? 4 : kind == 'c' ? 6 : kind == 'a' ? 7 : 0;
            if (takes == 0 || n.length == 0 || n.length % takes != 0) throw new IllegalArgumentException("path " + what);
            for (int i = 0; i < n.length; i += takes) {
                float ox = relative ? x : 0, oy = relative ? y : 0;
                if (takes == 1) {
                    if (kind == 'h') x = ox + n[i];
                    else y = oy + n[i];
                    pen.line(m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]);
                    lastX = x;
                    lastY = y;
                } else if (kind == 'a') {
                    float toX = ox + n[i + 5], toY = oy + n[i + 6];
                    arc(x, y, n[i], n[i + 1], n[i + 2], n[i + 3] != 0, n[i + 4] != 0, toX, toY, m, pen);
                    x = toX;
                    y = toY;
                    lastX = x;
                    lastY = y;
                } else if (takes == 2 && kind != 't') {
                    x = ox + n[i];
                    y = oy + n[i + 1];
                    float px = m[0] * x + m[2] * y + m[4], py = m[1] * x + m[3] * y + m[5];
                    if (kind == 'm' && i == 0) {
                        startX = x;
                        startY = y;
                        pen.move(px, py);
                    } else pen.line(px, py);
                    lastX = x;
                    lastY = y;
                } else if (kind == 'q' || kind == 't') {
                    // The same curve with two points instead of one.
                    float qx = kind == 'q' ? ox + n[i] : 2 * x - bendX, qy = kind == 'q' ? oy + n[i + 1] : 2 * y - bendY, x1 = x + (qx - x) * 2 / 3, y1 = y + (qy - y) * 2 / 3;
                    bendX = qx;
                    bendY = qy;
                    x = ox + n[i + takes - 2];
                    y = oy + n[i + takes - 1];
                    float x2 = x + (qx - x) * 2 / 3, y2 = y + (qy - y) * 2 / 3;
                    pen.curve(m[0] * x1 + m[2] * y1 + m[4], m[1] * x1 + m[3] * y1 + m[5], m[0] * x2 + m[2] * y2 + m[4], m[1] * x2 + m[3] * y2 + m[5],
                            m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]);
                    lastX = x;
                    lastY = y;
                } else {
                    float x1 = kind == 'c' ? ox + n[i] : 2 * x - lastX, y1 = kind == 'c' ? oy + n[i + 1] : 2 * y - lastY;
                    int at = i + takes - 4;
                    lastX = ox + n[at];
                    lastY = oy + n[at + 1];
                    x = ox + n[at + 2];
                    y = oy + n[at + 3];
                    pen.curve(m[0] * x1 + m[2] * y1 + m[4], m[1] * x1 + m[3] * y1 + m[5], m[0] * lastX + m[2] * lastY + m[4], m[1] * lastX + m[3] * lastY + m[5],
                            m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]);
                }
            }
        }
    }

    /** The two flags of an arc may be written without anything between them: "a1 1 0 011 1". */
    private static float[] arcs(String text) {
        List<Float> found = new ArrayList<>();
        Matcher number = FLAGGED.matcher(text);
        int at = 0;
        while (at < text.length() && !text.substring(at).isBlank()) {
            if (found.size() % 7 == 3 || found.size() % 7 == 4) {
                while (at < text.length() && (Character.isWhitespace(text.charAt(at)) || text.charAt(at) == ',')) at++;
                if (at == text.length() || text.charAt(at) != '0' && text.charAt(at) != '1') throw new IllegalArgumentException("arc");
                found.add((float) (text.charAt(at++) - '0'));
            } else {
                number.region(at, text.length());
                if (!number.lookingAt()) throw new IllegalArgumentException("arc");
                found.add(Float.parseFloat(number.group(1)));
                at = number.end();
            }
        }
        float[] all = new float[found.size()];
        for (int i = 0; i < all.length; i++) all[i] = found.get(i);
        return all;
    }

    /** An arc of an ellipse as curves of a quarter at most; the centre as in the SVG specification, appendix B.2.4. */
    private static void arc(double x, double y, double rx, double ry, double turned, boolean large, boolean sweep, double toX, double toY, float[] m, Pen pen) {
        rx = Math.abs(rx);
        ry = Math.abs(ry);
        if (rx == 0 || ry == 0) {
            pen.line((float) (m[0] * toX + m[2] * toY + m[4]), (float) (m[1] * toX + m[3] * toY + m[5]));
            return;
        }
        if (x == toX && y == toY) return;
        double cos = Math.cos(Math.toRadians(turned)), sin = Math.sin(Math.toRadians(turned)), dx = (x - toX) / 2, dy = (y - toY) / 2,
                px = cos * dx + sin * dy, py = -sin * dx + cos * dy, small = px * px / (rx * rx) + py * py / (ry * ry);
        if (small > 1) {
            rx *= Math.sqrt(small);
            ry *= Math.sqrt(small);
        }
        double under = rx * rx * py * py + ry * ry * px * px, k = Math.sqrt(Math.max(0, (rx * rx * ry * ry - under) / under)) * (large == sweep ? -1 : 1),
                qx = k * rx * py / ry, qy = -k * ry * px / rx, cx = cos * qx - sin * qy + (x + toX) / 2, cy = sin * qx + cos * qy + (y + toY) / 2,
                from = Math.atan2((py - qy) / ry, (px - qx) / rx), by = Math.atan2((-py - qy) / ry, (-px - qx) / rx) - from;
        if (sweep && by < 0) by += 2 * Math.PI;
        if (!sweep && by > 0) by -= 2 * Math.PI;
        int parts = (int) Math.ceil(Math.abs(by) / (Math.PI / 2) - 1e-6);
        double part = by / parts, pull = 4 / 3d * Math.tan(part / 4);
        for (int i = 0; i < parts; i++) {
            double a = from + i * part, b = a + part;
            double[][] points = {{Math.cos(a) - pull * Math.sin(a), Math.sin(a) + pull * Math.cos(a)}, {Math.cos(b) + pull * Math.sin(b), Math.sin(b) - pull * Math.cos(b)},
                    {Math.cos(b), Math.sin(b)}};
            float[] out = new float[6];
            for (int p = 0; p < 3; p++) {
                double ux = cx + cos * rx * points[p][0] - sin * ry * points[p][1], uy = cy + sin * rx * points[p][0] + cos * ry * points[p][1];
                out[p * 2] = (float) (m[0] * ux + m[2] * uy + m[4]);
                out[p * 2 + 1] = (float) (m[1] * ux + m[3] * uy + m[5]);
            }
            pen.curve(out[0], out[1], out[2], out[3], out[4], out[5]);
        }
    }
}
