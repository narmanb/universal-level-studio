package studio;

import static studio.Model.check;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Enforce primitive types on input (Gson otherwise accepts quoted numbers and booleans). Bound
 * allocations before reflective decoding of untrusted collections or property trees.
 */
final class JsonGuard implements TypeAdapterFactory {
  public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> type) {
    Class<?> c = type.getRawType();
    JsonToken token;
    if (c == String.class) token = JsonToken.STRING;
    else if (c == Boolean.class || c == boolean.class) token = JsonToken.BOOLEAN;
    else if (c == double.class || c == Double.class || c == int.class || c == float.class)
      token = JsonToken.NUMBER;
    else return null;
    TypeAdapter<T> next = gson.getDelegateAdapter(this, type);
    return new TypeAdapter<T>() {
      public T read(JsonReader in) throws IOException {
        if (in.peek() != token && !(in.peek() == JsonToken.NULL && !c.isPrimitive()))
          throw new JsonSyntaxException("Expected " + token + " at " + in.getPath());
        return next.read(in);
      }

      public void write(JsonWriter out, T v) throws IOException {
        next.write(out, v);
      }
    };
  }

  private int values, containers, fields;

  void scan(Path path) throws IOException {
    check(Files.size(path) <= Archive.FILE, "JSON exceeds limit");
    try (JsonReader r = new JsonReader(Files.newBufferedReader(path))) {
      r.setStrictness(Strictness.STRICT);
      value(r, 0);
      check(r.peek() == JsonToken.END_DOCUMENT, "Trailing data");
    }
  }

  private void value(JsonReader r, int depth) throws IOException {
    check(depth < 32 && ++values <= 1500000, "JSON nesting or value limit");
    switch (r.peek()) {
      case BEGIN_OBJECT:
        check(++containers <= 50000, "Too many JSON containers");
        Set<String> names = new HashSet<>();
        r.beginObject();
        while (r.hasNext()) {
          String key = r.nextName();
          check(
              ++fields <= 250000 && key.length() <= 256 && names.add(key),
              "Too many fields or duplicate JSON key");
          value(r, depth + 1);
        }
        r.endObject();
        break;
      case BEGIN_ARRAY:
        check(++containers <= 50000, "Too many JSON containers");
        r.beginArray();
        while (r.hasNext()) value(r, depth + 1);
        r.endArray();
        break;
      case STRING:
        check(r.nextString().length() <= 16384, "JSON string too long");
        break;
      case NUMBER:
        check(Double.isFinite(r.nextDouble()), "Nonfinite value");
        break;
      case BOOLEAN:
        r.nextBoolean();
        break;
      case NULL:
        r.nextNull();
        break;
      default:
        throw new JsonSyntaxException("Missing value at " + r.getPath());
    }
  }
}
