import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

// Bake TerrainView's gas and cracked wall draws into single-frame Studio tiles.
class RuinAtlas {
  public static void main(String[] args) throws Exception {
    File dir = new File(args[0]);
    BufferedImage atlas = ImageIO.read(new File(dir, "terrain_atlas.png"));
    BufferedImage gas = ImageIO.read(new File(dir, "gas_sac.png"));
    BufferedImage cracks = ImageIO.read(new File(dir, "cracks.png"));
    for (int x = 0; x < 64; x++)
      for (int y = 32; y < 48; y++) {
        Color c = new Color(cracks.getRGB(x, y), true);
        cracks.setRGB(
            x,
            y,
            new Color(
                    c.getRed(),
                    Math.round(c.getGreen() * .85f),
                    Math.round(c.getBlue() * .6f),
                    Math.round(c.getAlpha() * .9f))
                .getRGB());
      }
    BufferedImage out = new BufferedImage(1024, 768, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = out.createGraphics();
    for (int block = 0; block < 12; block++) {
      int zone = block / 2, slot = (zone == 5 ? 21 : zone * 3) + block % 2;
      int x = block % 4 * 256, y = block / 4 * 256;
      g.drawImage(atlas.getSubimage(slot % 8 * 256, slot / 8 * 256, 256, 256), x, y, null);
      for (int phase = 0; phase < 16; phase++) {
        int v = (phase % 4 + phase / 4) % 4;
        BufferedImage overlay =
            block % 2 == 0 ? gas.getSubimage(0, 0, 16, 16) : cracks.getSubimage(v * 16, 32, 16, 16);
        for (int mask = 0; mask < 16; mask++)
          g.drawImage(overlay, x + phase * 16, y + mask * 16, null);
      }
    }
    g.dispose();
    ImageIO.write(out, "png", new File(args[1]));
  }
}
