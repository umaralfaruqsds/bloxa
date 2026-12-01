package com.bloxa.tools;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * BUILD-TIME tool (not shipped): renders the BLOXA mark (same geometry as com.bloxa.ui.Brand and the Android
 * launcher vector) into a multi-resolution Windows .ico (PNG-compressed entries) and a 512px PNG.
 * Usage: IconExport <out.ico> <out.png>
 */
public final class IconExport {
    // Keep in sync with com.bloxa.ui.Brand (24-unit grid).
    static final double[] TOP = {11, 6, 19, 10.5, 11, 15, 3, 10.5};
    static final double[] LEFT = {3, 10.5, 11, 15, 11, 23, 3, 18.5};
    static final double[] RIGHT = {19, 10.5, 19, 18.5, 11, 23, 11, 15};
    static final double[] S_TOP = {18, 1, 22, 3.25, 18, 5.5, 14, 3.25};
    static final double[] S_LEFT = {14, 3.25, 18, 5.5, 18, 9.5, 14, 7.25};
    static final double[] S_RIGHT = {22, 3.25, 22, 7.25, 18, 9.5, 18, 5.5};

    public static void main(String[] args) throws IOException {
        Path ico = Path.of(args[0]);
        Path png = Path.of(args[1]);
        Files.createDirectories(ico.toAbsolutePath().getParent());
        int[] sizes = {16, 20, 24, 32, 40, 48, 64, 128, 256};
        List<byte[]> pngs = new ArrayList<>();
        for (int s : sizes) pngs.add(encode(render(s)));
        Files.write(ico, ico(sizes, pngs));
        ImageIO.write(render(512), "png", png.toFile());
        System.out.println("wrote " + ico + " (" + sizes.length + " sizes) and " + png);
    }

    static BufferedImage render(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double scale = size / 24.0;
        g.setTransform(AffineTransform.getScaleInstance(scale, scale));
        fill(g, TOP, new GradientPaint(3, 6, new Color(0xA996FF), 19, 15, new Color(0x22D3EE)));
        fill(g, LEFT, new Color(0x7B61FF));
        fill(g, RIGHT, new Color(0x5536E0));
        fill(g, S_TOP, new Color(0x7BE7F7));
        fill(g, S_LEFT, new Color(0x22D3EE));
        fill(g, S_RIGHT, new Color(0x0EA5C4));
        g.dispose();
        return img;
    }

    private static void fill(Graphics2D g, double[] pts, Paint paint) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(pts[0], pts[1]);
        for (int i = 2; i < pts.length; i += 2) p.lineTo(pts[i], pts[i + 1]);
        p.closePath();
        g.setPaint(paint);
        g.fill(p);
    }

    private static byte[] encode(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    /** ICO container with PNG-compressed images (supported since Windows Vista). */
    static byte[] ico(int[] sizes, List<byte[]> images) {
        int headerSize = 6 + 16 * sizes.length;
        int total = headerSize + images.stream().mapToInt(b -> b.length).sum();
        ByteBuffer b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        int offset = headerSize;
        for (int i = 0; i < sizes.length; i++) {
            int s = sizes[i];
            b.put((byte) (s >= 256 ? 0 : s)).put((byte) (s >= 256 ? 0 : s)).put((byte) 0).put((byte) 0);
            b.putShort((short) 1).putShort((short) 32).putInt(images.get(i).length).putInt(offset);
            offset += images.get(i).length;
        }
        images.forEach(b::put);
        return b.array();
    }

}
