package studio;

import static studio.Model.*;

import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Read only regular, bounded ZIP32 packages. Never use an entry as a filesystem path before
 * checking the directory.
 */
final class Archive {
  static final int MB = 1024 * 1024, TOTAL = 64 * MB, FILE = 20 * MB, MAX = 2048;

  static byte[] read(InputStream stream, int limit) throws IOException {
    try (InputStream in = stream;
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      check(in != null, "Cannot open file");
      byte[] b = new byte[32768];
      for (int n; (n = in.read(b)) != -1; ) {
        check(out.size() + n <= limit, "File too large");
        out.write(b, 0, n);
      }
      return out.toByteArray();
    }
  }

  static void path(String name) {
    check(name != null && name.length() <= 220, "Invalid path length");
    for (String part : name.split("/", -1))
      check(
          part.matches("[A-Za-z0-9_][-A-Za-z0-9_. ]{0,99}")
              && !part.endsWith(".")
              && !part.endsWith(" "),
          "Unsafe path: " + name);
  }

  private static int u16(ByteBuffer b, int pos) {
    return b.getShort(pos) & 65535;
  }

  // ZipInputStream alone hides Unix file types and accepts a truncated directory.
  private static String name(ByteBuffer b, int start, int len) {
    byte[] name = new byte[len];
    b.position(start);
    b.get(name);
    return new String(name, StandardCharsets.UTF_8);
  }

  private static Set<String> directory(ByteBuffer b) {
    b.order(ByteOrder.LITTLE_ENDIAN);
    int end = b.limit() - 22;
    while (end >= 0
        && end >= b.limit() - 65557
        && (b.getInt(end) != 0x06054b50 || end + 22 + u16(b, end + 20) != b.limit())) end--;
    check(end >= 0 && end >= b.limit() - 65557 && b.getInt(end + 4) == 0, "Incomplete ZIP");
    int count = u16(b, end + 10), pos = b.getInt(end + 16);
    check(
        count > 0
            && count <= MAX
            && count == u16(b, end + 8)
            && pos >= 0
            && (long) pos + b.getInt(end + 12) == end,
        "Invalid ZIP size/count");
    Set<String> names = new HashSet<>(), files = new HashSet<>(), parents = new HashSet<>();
    long total = 0;
    for (int i = 0; i < count; i++) {
      check(pos <= end - 46 && b.getInt(pos) == 0x02014b50, "Invalid ZIP directory");
      int len = u16(b, pos + 28), type = u16(b, pos + 40) & 0xf000;
      int size = b.getInt(pos + 24), compressed = b.getInt(pos + 20);
      int local = b.getInt(pos + 42);
      check(
          len <= 221
              && local >= 0
              && local <= end - 30
              && b.getInt(local) == 0x04034b50
              && u16(b, local + 26) == len,
          "Invalid ZIP entry");
      String name = name(b, pos + 46, len);
      check(name.equals(name(b, local + 30, len)), "Conflicting names: " + name);
      boolean dir = name.endsWith("/");
      check(
          (type == 0 || type == (dir ? 0x4000 : 0x8000)) && (u16(b, pos + 8) & 1) == 0,
          "Link, special or encrypted file: " + name);
      check(
          size >= 0
              && size <= FILE
              && compressed >= 0
              && (total += size) <= TOTAL
              && size <= Math.max(65536L, compressed * 200L),
          "Excessive expansion: " + name);
      String key = (dir ? name.substring(0, name.length() - 1) : name).toLowerCase(Locale.ROOT);
      path(key);
      check(names.add(key), "Duplicate entry: " + name);
      if (!dir) files.add(key);
      for (int k = key.indexOf('/'); k >= 0; k = key.indexOf('/', k + 1))
        parents.add(key.substring(0, k));
      pos += 46 + len + u16(b, pos + 30) + u16(b, pos + 32);
    }
    check(pos == end && Collections.disjoint(files, parents), "Conflicting ZIP directory");
    return names;
  }

  static void unpack(InputStream in, Path root) throws IOException {
    Path archive = Files.createTempFile(root.getParent(), "input", ".zip");
    try {
      try (InputStream stream = in;
          OutputStream out = Files.newOutputStream(archive)) {
        check(stream != null, "Cannot open ZIP");
        byte[] buffer = new byte[32768];
        int total = 0;
        for (int n; (n = stream.read(buffer)) != -1; ) {
          check((total += n) <= TOTAL, "ZIP exceeds 64 MiB");
          out.write(buffer, 0, n);
        }
      }
      Set<String> names;
      try (FileChannel channel = FileChannel.open(archive)) {
        check(channel.size() >= 22, "Incomplete ZIP");
        names = directory(channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size()));
      }
      extract(archive, root, names);
    } finally {
      Files.deleteIfExists(archive);
    }
  }

  private static void extract(Path archive, Path root, Set<String> names) throws IOException {
    int left = TOTAL;
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
      for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
        String name = e.getName();
        String key = e.isDirectory() ? name.substring(0, name.length() - 1) : name;
        path(key);
        check(names.remove(key.toLowerCase(Locale.ROOT)), "Unlisted entry: " + key);
        Path file = root.resolve(key);
        Files.createDirectories(file.getParent());
        if (e.isDirectory()) Files.createDirectories(file);
        try (OutputStream out =
            e.isDirectory()
                ? new ByteArrayOutputStream()
                : Files.newOutputStream(file, StandardOpenOption.CREATE_NEW)) {
          byte[] buf = new byte[32768];
          int size = 0;
          for (int n; (n = zip.read(buf)) != -1; ) {
            check(
                !e.isDirectory() && (left -= n) >= 0 && (size += n) <= FILE,
                "Oversized entry: " + name);
            out.write(buf, 0, n);
          }
          check(
              size <= Math.max(65536L, e.getCompressedSize() * 200L), "Suspicious ratio: " + name);
        }
      }
    }
    check(names.isEmpty(), "Missing ZIP entries");
  }

  static final class Writer implements Closeable {
    final ZipOutputStream zip;
    int left = TOTAL, count = 0;

    Writer(OutputStream out) {
      zip = new ZipOutputStream(out);
    }

    void put(String name, byte[] data) throws IOException {
      path(name);
      check(
          ++count <= MAX && data.length <= FILE && (left -= data.length) >= 0,
          "Export exceeds ZIP limits");
      ZipEntry entry = new ZipEntry(name);
      entry.setTime(315532800000L);
      // Uniform grids can themselves exceed the expansion limit. Store such files verbatim.
      if (data.length > 65536) {
        Deflater test = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
        try {
          test.setInput(data);
          test.finish();
          int threshold = (data.length + 199) / 200;
          if (test.deflate(new byte[threshold]) < threshold) {
            CRC32 crc = new CRC32();
            crc.update(data);
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(data.length);
            entry.setCompressedSize(data.length);
            entry.setCrc(crc.getValue());
          }
        } finally {
          test.end();
        }
      }
      zip.putNextEntry(entry);
      zip.write(data);
      zip.closeEntry();
    }

    void text(String name, String content) throws IOException {
      put(name, content.getBytes(StandardCharsets.UTF_8));
    }

    public void close() throws IOException {
      zip.close();
    }
  }
}
