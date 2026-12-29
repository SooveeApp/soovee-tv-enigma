import java.awt.*;
import java.awt.font.TextLayout;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Draws the front of the icon and the banner for the home screens from the logo without its frame:
 * java tools/banner/Banner.java font.ttf motif.png res-folder [line under the name]
 */
class Banner {
    public static void main(String[] args) throws Exception {
        BufferedImage motif = ImageIO.read(new File(args[1]));
        File folder = new File(args[2], "drawable-xxxhdpi");
        // 108 dp at four pixels; the logo's 940 wide tile is the 72 dp every mask leaves visible.
        BufferedImage front = new BufferedImage(432, 432, BufferedImage.TYPE_INT_ARGB);
        double side = 1024 * 288 / 940.0;
        put(front.createGraphics(), motif, (432 - side) / 2, (432 - side) / 2, side);
        ImageIO.write(front, "png", new File(folder, "ic_logo.png"));

        BufferedImage image = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setPaint(new LinearGradientPaint(0, 0, 640, 360, new float[]{0, .45f, 1}, new Color[]{new Color(0x0A1F5C), new Color(0x050A2E), new Color(0x1C0638)}));
        g.fillRect(0, 0, 640, 360);
        put(g, motif, -32, 18, 324);
        Font font = Font.createFont(Font.TRUETYPE_FONT, new File(args[0])).deriveFont(74f);
        boolean line = args.length > 3;
        float x = 252, base = line ? 192 : 206;
        x = write(g, font, "Soovee ", x, base, Color.WHITE, 3.2f);
        write(g, font, "TV", x, base, new Color(0x3DD3FF), 3.2f);
        if (line) write(g, font.deriveFont(30f), args[3], 256, 240, new Color(0xB9C6E8), 1);
        ImageIO.write(image, "png", new File(folder, "banner.png"));
    }

    /** The font file opens in its thinnest weight, so an outline adds the rest. */
    static float write(Graphics2D g, Font font, String text, float x, float y, Color colour, float weight) {
        Shape shape = font.createGlyphVector(g.getFontRenderContext(), text).getOutline(x, y);
        g.setColor(colour);
        g.fill(shape);
        g.setStroke(new BasicStroke(weight, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
        return x + (float) font.getStringBounds(text, g.getFontRenderContext()).getWidth();
    }

    static void put(Graphics2D g, BufferedImage from, double x, double y, double side) {
        BufferedImage half = from;
        while (half.getWidth() > side * 2) {
            BufferedImage next = new BufferedImage(half.getWidth() / 2, half.getHeight() / 2, BufferedImage.TYPE_INT_ARGB);
            Graphics2D q = next.createGraphics();
            q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            q.drawImage(half, 0, 0, next.getWidth(), next.getHeight(), null);
            half = next;
        }
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(half, new AffineTransform(side / half.getWidth(), 0, 0, side / half.getHeight(), x, y), null);
    }
}
