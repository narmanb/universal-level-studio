package studio;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class ArchiveTest {
  @Rule public TemporaryFolder dir = new TemporaryFolder();

  byte[] make(int size, String... entries) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(out)) {
      for (String name : entries) {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(new byte[size]);
        zip.closeEntry();
      }
    }
    return out.toByteArray();
  }

  void reject(byte[] input) throws Exception {
    Path folder = dir.newFolder().toPath();
    assertThrows(
        IllegalArgumentException.class,
        () -> Archive.unpack(new ByteArrayInputStream(input), folder));
    assertEquals(0, folder.toFile().list().length);
  }

  @Test
  public void unsafeEntries() throws Exception {
    reject(make(1, "a/../evil"));
    reject(make(1, "/evil"));
    reject(make(1, "e", "E"));
    reject(make(1, "a/b", "a"));
    reject(make(1, "folder", "folder/"));
    reject(make(1024 * 1024, "bomb"));
    byte[] symlink = make(1, "assets/x");
    int central = symlink.length - 22 - 46 - 8;
    symlink[central + 41] = (byte) 0xa1;
    reject(symlink);
    reject(java.util.Arrays.copyOf(symlink, symlink.length - 1));
    byte[] huge = make(1, "x");
    huge[huge.length - 22 - 46 - 1 + 27] = 2;
    reject(huge);
  }

  @Test
  public void denseLevelStillImportable() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (Archive.Writer zip = new Archive.Writer(out)) {
      zip.put("maps/full.json", new byte[500000]);
    }
    Path folder = dir.newFolder().toPath();
    Archive.unpack(new ByteArrayInputStream(out.toByteArray()), folder);
    assertEquals(500000, Files.size(folder.resolve("maps/full.json")));
  }

  @Test
  public void strictJson() throws Exception {
    Path path = dir.newFile().toPath();
    for (String invalid :
        new String[] {
          "{\"width\":1,\"width\":2}",
          "{\"width\":\"1\"}",
          "{\"autoTile\":\"false\"}",
          "[".repeat(50) + "0" + "]".repeat(50)
        }) {
      Files.write(path, invalid.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      assertThrows(IllegalArgumentException.class, () -> Library.parse(path, Model.Level.class));
    }
  }
}
