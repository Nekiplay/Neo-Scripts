package com.nekiplay.neoscripts.client.utils.render;

import java.awt.AlphaComposite;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.w3c.dom.Node;

// GIF frames may contain only a changed rectangle of the logical screen.
public record ShaderImage(int width, int height, List<int[]> frames, List<Long> ends) {
    private static int attr(Node node, String key) {
        return Integer.parseInt(node.getAttributes().getNamedItem(key).getNodeValue());
    }

    public static ShaderImage read(File file) throws IOException {
        try (var input = ImageIO.createImageInputStream(file)) {
            if (input == null) throw new IOException("Cannot open " + file);
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Unsupported image " + file);
            var reader = readers.next();
            try {
                reader.setInput(input);
                boolean gif = reader.getFormatName().equalsIgnoreCase("gif");
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if (gif) {
                    var meta = reader.getStreamMetadata();
                    var screen = meta.getAsTree(meta.getNativeMetadataFormatName()).getFirstChild().getNextSibling();
                    w = attr(screen, "logicalScreenWidth");
                    h = attr(screen, "logicalScreenHeight");
                }
                var frames = new ArrayList<int[]>();
                var ends = new ArrayList<Long>();
                int count = gif ? reader.getNumImages(true) : 1;
                if (count < 1 || w < 1 || h < 1 || w > 16384 || h > 16384 ||
                        (long) w * h * count > 64L * 1024 * 1024)
                    throw new IOException("Invalid or oversized shader image");
                var canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                long time = 0;
                for (int i = 0; i < count; i++) {
                    int x = 0, y = 0, delay = 10;
                    String disposal = "none";
                    if (gif) {
                        var meta = reader.getImageMetadata(i);
                        var tree = meta.getAsTree(meta.getNativeMetadataFormatName());
                        for (var n = tree.getFirstChild(); n != null; n = n.getNextSibling()) {
                            if (n.getNodeName().equals("ImageDescriptor")) {
                                x = attr(n, "imageLeftPosition");
                                y = attr(n, "imageTopPosition");
                            } else if (n.getNodeName().equals("GraphicControlExtension")) {
                                delay = attr(n, "delayTime");
                                disposal = n.getAttributes().getNamedItem("disposalMethod").getNodeValue();
                            }
                        }
                    }
                    if ((long)x + reader.getWidth(i) > w || (long)y + reader.getHeight(i) > h)
                        throw new IOException("Invalid frame bounds");
                    var patch = reader.read(i);
                    var previous = disposal.equals("restoreToPrevious") ? canvas.getData() : null;
                    var g = canvas.createGraphics();
                    try {
                        g.drawImage(patch, x, y, null);
                        frames.add(canvas.getRGB(0, 0, w, h, null, 0, w));
                        ends.add(time += delay == 0 ? 100 : delay * 10L);
                        if (previous != null) canvas.setData(previous);
                        if (disposal.equals("restoreToBackgroundColor")) {
                            g.setComposite(AlphaComposite.Clear);
                            g.fillRect(x, y, patch.getWidth(), patch.getHeight());
                        }
                    } finally {
                        g.dispose();
                    }
                }
                return new ShaderImage(w, h, frames, ends);
            } finally {
                reader.dispose();
            }
        }
    }

    int frame(long elapsed) {
        long t = elapsed % ends.getLast();
        int i = 0;
        while (t >= ends.get(i)) i++;
        return i;
    }
}
