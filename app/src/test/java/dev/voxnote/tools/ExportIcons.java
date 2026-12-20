package dev.voxnote.tools;

import dev.voxnote.testing.Fx;
import dev.voxnote.view.control.CatLogo;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.Group;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/**
 * Writes the installer and shortcut icons (ROADMAP Fase 7): the cat on a rounded chocolate tile, so
 * it stays visible on any wallpaper. Run with {@code ./gradlew :app:exportIcons}; the output is
 * committed to {@code packaging/icons/}.
 */
public final class ExportIcons {

  private static final int[] ICO_SIZES = {16, 24, 32, 48, 64, 128, 256};
  private static final Color CHOCOLATE = Color.web("#43281A");

  private ExportIcons() {}

  public static void main(String[] args) throws Exception {
    Path dir = Path.of(args.length > 0 ? args[0] : "packaging/icons");
    Files.createDirectories(dir);
    Fx.start();
    List<byte[]> pngs = new ArrayList<>();
    for (int size : ICO_SIZES) {
      pngs.add(png(size));
    }
    Files.write(dir.resolve("voxnote.png"), png(512));
    Files.write(dir.resolve("voxnote.ico"), ico(ICO_SIZES, pngs));
    System.out.println("Wrote " + dir.resolve("voxnote.ico") + " and voxnote.png");
    System.exit(0);
  }

  private static byte[] png(int size) throws Exception {
    return Fx.call(() -> {
      double radius = size * 0.22;
      Rectangle tile = new Rectangle(size, size, CHOCOLATE);
      tile.setArcWidth(radius * 2);
      tile.setArcHeight(radius * 2);
      // Small sizes need the cat bigger to stay readable.
      double scale = size <= 32 ? 0.96 : 0.84;
      CatLogo cat = new CatLogo(CatLogo.Variant.ON_CHOCOLATE, size * scale);
      cat.setLayoutX(size * (1 - scale) / 2);
      cat.setLayoutY(size * (1 - scale) / 2);
      Group group = new Group(tile, cat);
      SnapshotParameters params = new SnapshotParameters();
      params.setFill(Color.TRANSPARENT);
      WritableImage image = group.snapshot(params, new WritableImage(size, size));
      try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
        java.awt.image.BufferedImage awt =
            new java.awt.image.BufferedImage(
                size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size; y++) {
          for (int x = 0; x < size; x++) {
            awt.setRGB(x, y, image.getPixelReader().getArgb(x, y));
          }
        }
        javax.imageio.ImageIO.write(awt, "png", out);
        return out.toByteArray();
      } catch (IOException e) {
        throw new IllegalStateException(e);
      }
    });
  }

  /** An ICO file whose entries are PNGs (supported since Windows Vista). */
  static byte[] ico(int[] sizes, List<byte[]> pngs) {
    int header = 6 + 16 * sizes.length;
    int total = header + pngs.stream().mapToInt(p -> p.length).sum();
    ByteBuffer b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
    b.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
    int offset = header;
    for (int i = 0; i < sizes.length; i++) {
      int s = sizes[i] >= 256 ? 0 : sizes[i];
      b.put((byte) s).put((byte) s).put((byte) 0).put((byte) 0);
      b.putShort((short) 1).putShort((short) 32);
      b.putInt(pngs.get(i).length).putInt(offset);
      offset += pngs.get(i).length;
    }
    pngs.forEach(b::put);
    return b.array();
  }
}
