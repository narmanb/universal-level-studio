# Universal Level Studio implementation plan

Base is wandsmire/NotTiled master and narmanb/universal-level-studio master
d747cb8f8535963352438e0a04d87e4b56108000, Android 2.3.4 (2030402).
Use feature/universal-level-studio only.

* Gradle 8.13 / Android plugin 8.13.2, JDK 17, SDK 36. The original libGDX
  MyGdxGame owns Scene2D panels, longPress/pan, layer histories, TMX/JSON I/O,
  terrain painting and rendering in one class. layer/obj use numeric GIDs,
  object lists, groups and properties. TmxCompatScan checks unsupported TMX
  features. MainActivity and SafDocumentStore support document trees.
* Share the Terrainify corner propagation and tileset lookup code with a
  dedicated Android pack workspace. Keep the legacy app, samples, desktop,
  3D and native file paths available unchanged. Stable pack IDs, anchored
  sprites and typed instance data need a richer canonical document. Use
  declarative data only, system document streams and private storage.
* Build an isolated Studio target with the same wrapper/toolchain. The upstream
  README grants GPL-3.0-or-later, see LICENSE.md. Keep credits and source
  notices. android/assets/credits.txt names Kyrise and contributors but does
  not establish redistribution rights for every sample, font or game asset.
  Exclude legacy asset trees, keys and game runtime dependencies from Studio.
  Use original demonstration art. Users retain their own data and art rights.
* Implement and test import, version isolation, shared terrain, reversible
  editing, project recovery and portable packages. Connect to touch UI and
  verify samples through the real exporter, readers and Android debug build.
