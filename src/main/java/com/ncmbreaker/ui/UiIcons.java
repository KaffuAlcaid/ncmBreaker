package com.ncmbreaker.ui;

import com.ncmbreaker.DarkTheme;
import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;

public final class UiIcons {
    private UiIcons() {
    }

    public static Icon filePlus() {
        return stroke(16, null, g -> {
            var doc = new Path2D.Float();
            doc.moveTo(4f, 2.2f);
            doc.lineTo(9.5f, 2.2f);
            doc.lineTo(12.5f, 5.2f);
            doc.lineTo(12.5f, 13.8f);
            doc.lineTo(4f, 13.8f);
            doc.closePath();
            g.draw(doc);
            g.draw(new Line2D.Float(9.3f, 2.3f, 9.3f, 5.4f));
            g.draw(new Line2D.Float(9.3f, 5.4f, 12.4f, 5.4f));
            g.draw(new Line2D.Float(8.2f, 7.6f, 8.2f, 11.4f));
            g.draw(new Line2D.Float(6.3f, 9.5f, 10.1f, 9.5f));
        });
    }

    public static Icon folderPlus() {
        return stroke(16, null, g -> {
            drawFolderOutline(g);
            g.draw(new Line2D.Float(8f, 7.4f, 8f, 11.2f));
            g.draw(new Line2D.Float(6.1f, 9.3f, 9.9f, 9.3f));
        });
    }

    public static Icon musicFolder() {
        return stroke(16, null, g -> {
            drawFolderOutline(g);
            g.draw(new Line2D.Float(8.8f, 7.1f, 8.8f, 10.7f));
            g.draw(new Line2D.Float(8.8f, 7.1f, 10.8f, 6.7f));
            g.fill(new Ellipse2D.Float(6.5f, 9.5f, 2.5f, 2.0f));
        });
    }

    public static Icon info(boolean badge) {
        return new Icon() {
            @Override public int getIconWidth() { return 16; }
            @Override public int getIconHeight() { return 16; }
            @Override public void paintIcon(Component c, Graphics raw, int x, int y) {
                stroke(16, null, g -> {
                    g.draw(new Ellipse2D.Float(2.2f, 2.2f, 11.6f, 11.6f));
                    g.draw(new Line2D.Float(8f, 7.3f, 8f, 11.0f));
                    g.fill(new Ellipse2D.Float(7.2f, 4.5f, 1.6f, 1.6f));
                }).paintIcon(c, raw, x, y);
                if (badge) {
                    var g = (Graphics2D) raw.create();
                    try {
                        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g.translate(x, y);
                        g.setColor(DarkTheme.CHROME);
                        g.fill(new Ellipse2D.Float(10.0f, 0.8f, 5.4f, 5.4f));
                        g.setColor(DarkTheme.PRIMARY_HOVER);
                        g.fill(new Ellipse2D.Float(11.0f, 1.8f, 3.6f, 3.6f));
                    } finally {
                        g.dispose();
                    }
                }
            }
        };
    }

    public static Icon externalLink() {
        return stroke(16, null, g -> {
            var box = new Path2D.Float();
            box.moveTo(7.2f, 3.4f);
            box.lineTo(3.4f, 3.4f);
            box.lineTo(3.4f, 12.6f);
            box.lineTo(12.6f, 12.6f);
            box.lineTo(12.6f, 8.8f);
            g.draw(box);
            g.draw(new Line2D.Float(8.0f, 8.0f, 13.0f, 3.0f));
            var head = new Path2D.Float();
            head.moveTo(9.6f, 3.0f);
            head.lineTo(13.0f, 3.0f);
            head.lineTo(13.0f, 6.4f);
            g.draw(head);
        });
    }

    public static Icon play() {
        return stroke(15, null, g -> {
            var tri = new Path2D.Float();
            tri.moveTo(4.5f, 3.0f);
            tri.lineTo(12.2f, 7.5f);
            tri.lineTo(4.5f, 12.0f);
            tri.closePath();
            g.draw(tri);
        });
    }

    public static Icon stop() {
        return stroke(15, null, g -> g.fill(new RoundRectangle2D.Float(3.8f, 3.8f, 7.4f, 7.4f, 2.0f, 2.0f)));
    }

    public static Icon stopSmall() {
        return stroke(13, null, g -> g.fill(new RoundRectangle2D.Float(3.1f, 3.1f, 6.8f, 6.8f, 1.8f, 1.8f)));
    }

    public static Icon equalizer(int size, double phase, Color color) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics raw, int x, int y) {
                var g = (Graphics2D) raw.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                    g.translate(x, y);
                    g.setColor(color != null ? color : DarkTheme.PRIMARY_HOVER);

                    float barW = Math.max(2.0f, size * 0.155f);
                    float gap = Math.max(1.9f, size * 0.145f);
                    float totalW = barW * 3f + gap * 2f;
                    float startX = (size - totalW) / 2f;
                    float floorY = size - 2.0f;
                    float maxH = size - 4.0f;

                    float r1 = 0.36f + 0.62f * (0.5f + 0.5f * (float) Math.sin(phase));
                    float r2 = 0.42f + 0.58f * (0.5f + 0.5f * (float) Math.sin(phase * 1.35 + 1.85));
                    float r3 = 0.34f + 0.64f * (0.5f + 0.5f * (float) Math.sin(phase * 1.15 + 3.70));
                    float[] ratios = {r1, r2, r3};

                    for (int i = 0; i < 3; i++) {
                        float h = Math.max(barW, maxH * ratios[i]);
                        float bx = startX + i * (barW + gap);
                        g.fill(new RoundRectangle2D.Float(bx, floorY - h, barW, h, barW, barW));
                    }
                } finally {
                    g.dispose();
                }
            }
        };
    }

    public static Icon spinner(int size, double phase, Color color) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics raw, int x, int y) {
                var g = (Graphics2D) raw.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                    g.translate(x, y);
                    Color base = color != null ? color : DarkTheme.PRIMARY_HOVER;
                    float pad = 2.1f;
                    float d = size - pad * 2f;
                    g.setStroke(new BasicStroke(1.65f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), 56));
                    g.draw(new Ellipse2D.Float(pad, pad, d, d));
                    g.setColor(base);
                    float startDeg = (float) ((-Math.toDegrees(phase)) % 360.0);
                    g.draw(new Arc2D.Float(pad, pad, d, d, startDeg, 110f, Arc2D.OPEN));
                } finally {
                    g.dispose();
                }
            }
        };
    }

    public static Icon folder() {
        return stroke(16, null, UiIcons::drawFolderOutline);
    }

    private static void drawFolderOutline(Graphics2D g) {
        var path = new Path2D.Float();
        path.moveTo(2.2f, 4.2f);
        path.lineTo(6.2f, 4.2f);
        path.lineTo(7.6f, 5.8f);
        path.lineTo(13.8f, 5.8f);
        path.lineTo(13.8f, 12.8f);
        path.lineTo(2.2f, 12.8f);
        path.closePath();
        g.draw(path);
    }

    public static Icon image() {
        return stroke(16, null, g -> {
            g.draw(new RoundRectangle2D.Float(2.3f, 2.8f, 11.4f, 10.4f, 2.4f, 2.4f));
            g.draw(new Ellipse2D.Float(4.6f, 5.1f, 2.1f, 2.1f));
            var hills = new Path2D.Float();
            hills.moveTo(2.8f, 12.4f);
            hills.lineTo(6.8f, 8.6f);
            hills.lineTo(9.4f, 11f);
            hills.lineTo(11.2f, 9.3f);
            hills.lineTo(13.3f, 12.4f);
            g.draw(hills);
        });
    }

    public static Icon search() {
        return stroke(16, DarkTheme.MUTED, g -> {
            g.draw(new Ellipse2D.Float(2.8f, 2.8f, 8.2f, 8.2f));
            g.draw(new Line2D.Float(9.8f, 9.8f, 13.2f, 13.2f));
        });
    }

    public static Icon download() {
        return stroke(16, null, g -> {
            g.draw(new Line2D.Float(8f, 2.6f, 8f, 10.4f));
            var arrow = new Path2D.Float();
            arrow.moveTo(5.1f, 7.8f);
            arrow.lineTo(8f, 10.8f);
            arrow.lineTo(10.9f, 7.8f);
            g.draw(arrow);
            var tray = new Path2D.Float();
            tray.moveTo(3f, 11.2f);
            tray.lineTo(3f, 13.2f);
            tray.lineTo(13f, 13.2f);
            tray.lineTo(13f, 11.2f);
            g.draw(tray);
        });
    }

    public static Icon importSheet() {
        return stroke(16, null, g -> {
            g.draw(new RoundRectangle2D.Float(2.8f, 2.3f, 10.4f, 11.4f, 2.2f, 2.2f));
            g.draw(new Line2D.Float(8f, 10.8f, 8f, 5.4f));
            var arrow = new Path2D.Float();
            arrow.moveTo(5.8f, 7.6f);
            arrow.lineTo(8f, 5.3f);
            arrow.lineTo(10.2f, 7.6f);
            g.draw(arrow);
        });
    }

    public static Icon exportSheet() {
        return stroke(16, null, g -> {
            g.draw(new RoundRectangle2D.Float(2.5f, 2.5f, 11f, 11f, 2.2f, 2.2f));
            g.draw(new Line2D.Float(2.8f, 6.2f, 13.2f, 6.2f));
            g.draw(new Line2D.Float(2.8f, 9.8f, 13.2f, 9.8f));
            g.draw(new Line2D.Float(6.8f, 2.8f, 6.8f, 13.2f));
        });
    }

    public static Icon refresh() {
        return stroke(16, null, g -> {
            g.draw(new Arc2D.Float(2.8f, 2.8f, 10.4f, 10.4f, 35f, 290f, Arc2D.OPEN));
            var head = new Path2D.Float();
            head.moveTo(10.6f, 2.4f);
            head.lineTo(13.2f, 5.2f);
            head.lineTo(9.9f, 5.6f);
            g.draw(head);
        });
    }

    public static Icon trash() {
        return stroke(16, null, g -> {
            g.draw(new Line2D.Float(2.8f, 4.4f, 13.2f, 4.4f));
            g.draw(new Line2D.Float(6.2f, 2.6f, 9.8f, 2.6f));
            var bin = new Path2D.Float();
            bin.moveTo(4.2f, 4.6f);
            bin.lineTo(4.8f, 13.2f);
            bin.lineTo(11.2f, 13.2f);
            bin.lineTo(11.8f, 4.6f);
            g.draw(bin);
            g.draw(new Line2D.Float(6.8f, 7f, 6.8f, 11f));
            g.draw(new Line2D.Float(9.2f, 7f, 9.2f, 11f));
        });
    }

    public static Icon settings() {
        return stroke(16, null, g -> {
            g.draw(new Line2D.Float(2.5f, 4.5f, 13.5f, 4.5f));
            g.draw(new Line2D.Float(2.5f, 8.0f, 13.5f, 8.0f));
            g.draw(new Line2D.Float(2.5f, 11.5f, 13.5f, 11.5f));
            g.fill(new Ellipse2D.Float(4.8f, 2.9f, 3.2f, 3.2f));
            g.fill(new Ellipse2D.Float(9.0f, 6.4f, 3.2f, 3.2f));
            g.fill(new Ellipse2D.Float(5.6f, 9.9f, 3.2f, 3.2f));
        });
    }

    public static Icon more() {
        return stroke(16, null, g -> {
            g.fill(new Ellipse2D.Float(2.6f, 6.8f, 2.4f, 2.4f));
            g.fill(new Ellipse2D.Float(6.8f, 6.8f, 2.4f, 2.4f));
            g.fill(new Ellipse2D.Float(11.0f, 6.8f, 2.4f, 2.4f));
        });
    }

    public static Icon user() {
        return stroke(16, null, g -> {
            g.draw(new Ellipse2D.Float(5.2f, 2.6f, 5.6f, 5.6f));
            g.draw(new Arc2D.Float(2.8f, 9.2f, 10.4f, 7.6f, 0f, 180f, Arc2D.OPEN));
        });
    }

    public static Icon chevronDown() {
        return stroke(14, null, g -> {
            var p = new Path2D.Float();
            p.moveTo(3.5f, 5.2f);
            p.lineTo(7f, 8.8f);
            p.lineTo(10.5f, 5.2f);
            g.draw(p);
        });
    }

    public static Icon chevronRight() {
        return stroke(14, null, g -> {
            var p = new Path2D.Float();
            p.moveTo(5.2f, 3.5f);
            p.lineTo(8.8f, 7f);
            p.lineTo(5.2f, 10.5f);
            g.draw(p);
        });
    }

    public static Icon chevronLeft() {
        return stroke(14, null, g -> {
            var p = new Path2D.Float();
            p.moveTo(8.8f, 3.5f);
            p.lineTo(5.2f, 7f);
            p.lineTo(8.8f, 10.5f);
            g.draw(p);
        });
    }

    public static Icon arrowLeft() {
        return stroke(16, null, g -> {
            g.draw(new Line2D.Float(13f, 8f, 3.5f, 8f));
            var p = new Path2D.Float();
            p.moveTo(7f, 4.5f);
            p.lineTo(3.3f, 8f);
            p.lineTo(7f, 11.5f);
            g.draw(p);
        });
    }

    public static Icon history() {
        return stroke(14, DarkTheme.MUTED, g -> {
            g.draw(new Ellipse2D.Float(2.0f, 2.0f, 10.0f, 10.0f));
            var p = new Path2D.Float();
            p.moveTo(7f, 4.4f);
            p.lineTo(7f, 7.2f);
            p.lineTo(9.1f, 8.5f);
            g.draw(p);
        });
    }

    public static Icon dropzoneAudio(int size) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics raw, int x, int y) {
                var g = (Graphics2D) raw.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                    g.translate(x, y);
                    float s = size / 48f;
                    g.scale(s, s);
                    g.setColor(DarkTheme.SELECTION);
                    g.fill(new RoundRectangle2D.Float(4f, 4f, 40f, 40f, 14f, 14f));
                    g.setColor(DarkTheme.SELECTION_BORDER);
                    g.setStroke(new BasicStroke(1.3f));
                    g.draw(new RoundRectangle2D.Float(4f, 4f, 40f, 40f, 14f, 14f));

                    g.setColor(DarkTheme.PRIMARY_HOVER);
                    g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Float(15f, 22f, 15f, 28f));
                    g.draw(new Line2D.Float(21f, 17f, 21f, 32f));
                    g.draw(new Line2D.Float(27f, 14f, 27f, 34f));
                    g.draw(new Line2D.Float(33f, 20f, 33f, 29f));
                } finally {
                    g.dispose();
                }
            }
        };
    }

    public static Icon loginPrompt(int size) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics raw, int x, int y) {
                var g = (Graphics2D) raw.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                    g.translate(x, y);
                    float s = size / 48f;
                    g.scale(s, s);
                    g.setColor(DarkTheme.SELECTION);
                    g.fill(new RoundRectangle2D.Float(4f, 4f, 40f, 40f, 14f, 14f));
                    g.setColor(DarkTheme.SELECTION_BORDER);
                    g.setStroke(new BasicStroke(1.3f));
                    g.draw(new RoundRectangle2D.Float(4f, 4f, 40f, 40f, 14f, 14f));

                    g.setColor(DarkTheme.PRIMARY_HOVER);
                    g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Ellipse2D.Float(18.5f, 13.5f, 11f, 11f));
                    g.draw(new Arc2D.Float(13.5f, 26.5f, 21f, 14f, 0f, 180f, Arc2D.OPEN));
                } finally {
                    g.dispose();
                }
            }
        };
    }

    public static BufferedImage createAppIcon(int size) {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            graphics.scale(size / 256.0, size / 256.0);

            graphics.setColor(DarkTheme.CHROME);
            graphics.fillRoundRect(10, 10, 236, 236, 56, 56);
            graphics.setColor(DarkTheme.BORDER);
            graphics.setStroke(new BasicStroke(6f));
            graphics.drawRoundRect(10, 10, 236, 236, 56, 56);

            graphics.setColor(DarkTheme.SELECTION);
            graphics.fillRoundRect(54, 106, 148, 100, 28, 28);

            graphics.setColor(DarkTheme.PRIMARY);
            graphics.setStroke(new BasicStroke(14f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            graphics.drawRoundRect(58, 110, 140, 92, 24, 24);
            graphics.drawArc(74, 46, 112, 112, 180, -135);

            graphics.setColor(DarkTheme.TEXT);
            graphics.setStroke(new BasicStroke(12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            graphics.drawLine(98, 146, 98, 170);
            graphics.drawLine(128, 132, 128, 182);
            graphics.drawLine(158, 142, 158, 174);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static Icon stroke(int size, Color fixedColor, Consumer<Graphics2D> painter) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics raw, int x, int y) {
                var g = (Graphics2D) raw.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                    g.translate(x, y);
                    if (c != null && !c.isEnabled()) {
                        g.setColor(DarkTheme.DISABLED);
                    } else if (fixedColor != null) {
                        g.setColor(fixedColor);
                    } else if (c != null && c.getForeground() != null) {
                        g.setColor(c.getForeground());
                    } else {
                        g.setColor(DarkTheme.TEXT);
                    }
                    g.setStroke(new BasicStroke(1.55f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    painter.accept(g);
                } finally {
                    g.dispose();
                }
            }
        };
    }
}
